package com.realestate.transaction.service;

import com.realestate.transaction.domain.DealKind;
import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.RegionSummaryResponse;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.repository.BuildingRepository;
import com.realestate.transaction.repository.BuildingRepository.DongAggregateRow;
import com.realestate.transaction.repository.MapPriceRepositories;
import com.realestate.transaction.repository.MapPriceRepository.RegionPriceRow;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** 법정동별 건물 집계를 지역(시도, 시군구, 법정동)으로 더하고, 지역마다 대표 평형대와 가격을 붙인다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RegionSummaryService {

    private final BuildingRepository buildingRepository;
    private final MapPriceRepositories mapPriceRepositories;

    /**
     * 지역 요약 목록. 그 주거 형태들 건물의 법정동별 집계를 unit 에 맞게 더한다.
     * 가격은 그 지역에서 세대수가 가장 많은 평형대의 값이고, 그 거래 유형의 오늘부터 1년 전까지의 거래를 쓴다 (RegionSummaryResponse 참고).
     * 지역 수가 정해져 있어(수도권은 시도 3, 시군구 80여 개, 법정동 1천여 개) 범위 없이 전부 돌려준다.
     * 결과는 조건(단위, 주거 형태, 거래 유형)마다 메모리에 잠깐 담아 두고 다시 쓴다. 같은 조건이 동시에 여러 번 와도 계산은 한 번만 한다.
     */
    @Cacheable(cacheNames = "regionSummaries", sync = true)
    public List<RegionSummaryResponse> findRegionSummaries(RegionUnit unit, Set<HousingType> housingTypes, DealKind dealKind) {
        Set<String> names = HousingType.names(housingTypes);
        int codeLength = regionCodeLength(unit);
        Map<String, RegionSum> sums = new TreeMap<>();
        for (DongAggregateRow row : buildingRepository.findDongAggregates(names)) {
            String code = (row.getSigunguCode() + row.getLegalDongCode()).substring(0, codeLength);
            sums.computeIfAbsent(code, key -> new RegionSum(regionName(unit, row))).add(row);
        }
        Map<String, RegionPriceRow> prices = new HashMap<>();
        for (RegionPriceRow row : mapPriceRepositories.of(dealKind).findRegionPrices(names, LocalDate.now().minusYears(1), codeLength)) {
            prices.put(row.getRegionCode(), row);
        }

        // 지역 코드 순서로 돌려준다
        return sums.entrySet().stream()
                .map(entry -> entry.getValue().toResponse(unit, prices.get(entry.getKey())))
                .toList();
    }

    /** 지역 코드의 길이. 지역 코드는 시군구 코드(5자리) + 법정동 코드(5자리)의 앞부분이고, 시도는 시군구 코드의 앞 2자리다. */
    private static int regionCodeLength(RegionUnit unit) {
        return switch (unit) {
            case SIDO -> 2;
            case SIGUNGU -> 5;
            case DONG -> 10;
        };
    }

    /** 법정동 한 줄이 그 단위에서 속하는 지역의 이름. 수집 대상에 없는 시군구는 시도·시군구 이름 자리에 시군구 코드를 쓴다. */
    private static String regionName(RegionUnit unit, DongAggregateRow row) {
        // 시군구 이름은 "서울특별시 강남구", "경기도 수원시 장안구" 모양이라 첫 칸이 시도 이름이다
        String fullName = row.getSigunguName() == null ? row.getSigunguCode() : row.getSigunguName();
        int space = fullName.indexOf(' ');
        return switch (unit) {
            case SIDO -> space < 0 ? fullName : fullName.substring(0, space);
            case SIGUNGU -> space < 0 ? fullName : fullName.substring(space + 1);
            case DONG -> row.getLegalDongName();
        };
    }

    /** 지역 하나로 더해 가는 건물 수와 좌표 합. */
    private static final class RegionSum {
        private final String name;
        private long buildingCount;
        private BigDecimal latitudeSum = BigDecimal.ZERO;
        private BigDecimal longitudeSum = BigDecimal.ZERO;

        private RegionSum(String name) {
            this.name = name;
        }

        private void add(DongAggregateRow row) {
            buildingCount += row.getBuildingCount();
            latitudeSum = latitudeSum.add(row.getLatitudeSum());
            longitudeSum = longitudeSum.add(row.getLongitudeSum());
        }

        /** price 는 그 지역에 최근 거래가 없으면 null 이다. */
        private RegionSummaryResponse toResponse(RegionUnit unit, RegionPriceRow price) {
            BigDecimal count = BigDecimal.valueOf(buildingCount);
            return new RegionSummaryResponse(
                    unit, name,
                    latitudeSum.divide(count, 6, RoundingMode.HALF_UP),
                    longitudeSum.divide(count, 6, RoundingMode.HALF_UP),
                    price == null ? null : price.getArea(),
                    price == null ? null : price.getAverageAmount());
        }
    }
}

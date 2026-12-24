package com.realestate.transaction.service;

import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.RegionSummaryResponse;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.repository.BuildingRepository;
import com.realestate.transaction.repository.BuildingRepository.DongAggregateRow;
import com.realestate.transaction.repository.BuildingRepository.DongAreaBandRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 법정동별 집계를 지역(시도, 시군구, 법정동)으로 더해 지역마다 대표 평형대와 가격을 고른다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RegionSummaryService {

    private final BuildingRepository buildingRepository;

    /**
     * 지역 요약 목록. 그 주거 형태들 건물의 법정동별 집계를 unit 에 맞게 더한다. 가격은 오늘부터 1년 전까지의 거래를 쓴다.
     * 가격은 그 지역에서 세대수가 가장 많은 평형대의 값이다 (RegionSummaryResponse 참고).
     * 지역 수가 정해져 있어(수도권은 시도 3, 시군구 80여 개, 법정동 1천여 개) 범위 없이 전부 돌려준다.
     */
    public List<RegionSummaryResponse> findRegionSummaries(RegionUnit unit, Set<HousingType> housingTypes) {
        Set<String> names = HousingType.names(housingTypes);
        Map<String, RegionSum> sums = new LinkedHashMap<>();
        for (DongAggregateRow row : buildingRepository.findDongAggregates(names)) {
            String code = regionCode(unit, row.getSigunguCode(), row.getLegalDongCode());
            sums.computeIfAbsent(code, key -> new RegionSum(regionName(unit, row))).add(row);
        }
        for (DongAreaBandRow row : buildingRepository.findDongAreaBands(names, LocalDate.now().minusYears(1))) {
            RegionSum sum = sums.get(regionCode(unit, row.getSigunguCode(), row.getLegalDongCode()));
            if (sum != null) {
                sum.add(row);
            }
        }

        // 지역 코드 순서로 돌려준다
        return sums.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getValue().toResponse(unit))
                .toList();
    }

    /** 법정동 한 줄이 그 단위에서 속하는 지역의 코드. 시도는 시군구 코드의 앞 2자리, 법정동은 시군구 코드 + 법정동 코드다. */
    private static String regionCode(RegionUnit unit, String sigunguCode, String legalDongCode) {
        return switch (unit) {
            case SIDO -> sigunguCode.substring(0, 2);
            case SIGUNGU -> sigunguCode;
            case DONG -> sigunguCode + legalDongCode;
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

    /** 지역 하나로 더해 가는 값. */
    private static final class RegionSum {
        private final String name;
        private long buildingCount;
        private BigDecimal latitudeSum = BigDecimal.ZERO;
        private BigDecimal longitudeSum = BigDecimal.ZERO;
        /** 평형대 → 세대수, 가격 있는 건물 수, 건물별 평균가의 합 */
        private final Map<Integer, Band> bands = new HashMap<>();

        private RegionSum(String name) {
            this.name = name;
        }

        private void add(DongAggregateRow row) {
            buildingCount += row.getBuildingCount();
            latitudeSum = latitudeSum.add(row.getLatitudeSum());
            longitudeSum = longitudeSum.add(row.getLongitudeSum());
        }

        private void add(DongAreaBandRow row) {
            Band band = bands.computeIfAbsent(row.getBand(), key -> new Band(key));
            band.households += row.getHouseholds();
            band.pricedCount += row.getPricedCount();
            if (row.getAmountSum() != null) {
                band.amountSum = band.amountSum.add(row.getAmountSum());
            }
        }

        /** 최근 거래가 있는 평형대 중 세대수가 가장 많은 것. 세대수가 같으면 거래한 건물이 많은 쪽, 그다음은 작은 평형. */
        private Band representative() {
            return bands.values().stream()
                    .filter(band -> band.pricedCount > 0)
                    .max(Comparator.comparingLong((Band band) -> band.households)
                            .thenComparingLong(band -> band.pricedCount)
                            .thenComparing(band -> -band.area))
                    .orElse(null);
        }

        private RegionSummaryResponse toResponse(RegionUnit unit) {
            BigDecimal count = BigDecimal.valueOf(buildingCount);
            Band band = representative();
            return new RegionSummaryResponse(
                    unit, name,
                    latitudeSum.divide(count, 6, RoundingMode.HALF_UP),
                    longitudeSum.divide(count, 6, RoundingMode.HALF_UP),
                    band == null ? null : band.area,
                    band == null ? null : band.amountSum.divide(BigDecimal.valueOf(band.pricedCount), 0, RoundingMode.HALF_UP).longValue());
        }
    }

    /** 지역 안의 평형대 하나. */
    private static final class Band {
        private final int area;
        private long households;
        private long pricedCount;
        private BigDecimal amountSum = BigDecimal.ZERO;

        private Band(int area) {
            this.area = area;
        }
    }
}

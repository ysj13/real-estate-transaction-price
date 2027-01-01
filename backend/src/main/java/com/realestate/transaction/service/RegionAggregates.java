package com.realestate.transaction.service;

import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.repository.BuildingRepository;
import com.realestate.transaction.repository.BuildingRepository.DongAggregateRow;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 법정동별 건물 집계를 지역(시도, 시군구, 법정동)으로 더한다. 지역 요약과 지역 이름 검색이 같이 쓴다.
 * 지역은 그 주거 형태의 좌표가 있는 건물이 하나라도 있는 곳만 나온다.
 */
@Component
@RequiredArgsConstructor
public class RegionAggregates {

    private final BuildingRepository buildingRepository;

    /**
     * 그 단위의 지역들. 지역 코드 순서다.
     * 건물 전체를 세는 집계라 결과를 조건(단위, 주거 형태)마다 메모리에 잠깐 담아 두고 다시 쓴다.
     */
    @Cacheable(cacheNames = "regionAggregates", sync = true)
    @Transactional(readOnly = true, timeoutString = "${query.region-summary-timeout-seconds}")
    public List<RegionAggregate> findAll(RegionUnit unit, Set<HousingType> housingTypes) {
        int codeLength = codeLength(unit);
        Map<String, Sum> sums = new TreeMap<>();
        for (DongAggregateRow row : buildingRepository.findDongAggregates(HousingType.names(housingTypes))) {
            String code = (row.getSigunguCode() + row.getLegalDongCode()).substring(0, codeLength);
            sums.computeIfAbsent(code, key -> new Sum(unit, key, row)).add(row);
        }
        return sums.values().stream().map(Sum::toAggregate).toList();
    }

    /** 지역 코드의 길이. 지역 코드는 시군구 코드(5자리) + 법정동 코드(5자리)의 앞부분이고, 시도는 시군구 코드의 앞 2자리다. */
    public static int codeLength(RegionUnit unit) {
        return switch (unit) {
            case SIDO -> 2;
            case SIGUNGU -> 5;
            case DONG -> 10;
        };
    }

    /**
     * 지역 하나.
     *
     * @param code          시도는 2자리, 시군구는 5자리, 법정동은 시군구 5자리 + 법정동 5자리
     * @param name          "서울특별시", "강남구", "수원시 장안구", "역삼동". 수집 대상에 없는 시군구는 시도·시군구 이름 자리에 시군구 코드
     * @param parentName    시군구는 시도 이름, 법정동은 시도와 시군구 이름("서울특별시 강남구"). 시도이거나 모르면 null
     * @param buildingCount 그 지역의 건물 수
     * @param latitude      그 지역 건물 좌표의 평균 (WGS84)
     * @param longitude     그 지역 건물 좌표의 평균 (WGS84)
     */
    public record RegionAggregate(RegionUnit unit, String code, String name, String parentName, long buildingCount,
                                  BigDecimal latitude, BigDecimal longitude) {
    }

    /** 지역 하나로 더해 가는 건물 수와 좌표 합. 이름은 그 지역의 첫 법정동 줄에서 정한다. */
    private static final class Sum {
        private final RegionUnit unit;
        private final String code;
        private final String name;
        private final String parentName;
        private long buildingCount;
        private BigDecimal latitudeSum = BigDecimal.ZERO;
        private BigDecimal longitudeSum = BigDecimal.ZERO;

        private Sum(RegionUnit unit, String code, DongAggregateRow row) {
            // 시군구 이름은 "서울특별시 강남구", "경기도 수원시 장안구" 모양이라 첫 칸이 시도 이름이다
            String sigunguName = row.getSigunguName();
            String fullName = sigunguName == null ? row.getSigunguCode() : sigunguName;
            int space = fullName.indexOf(' ');
            String sidoName = space < 0 ? fullName : fullName.substring(0, space);
            this.unit = unit;
            this.code = code;
            this.name = switch (unit) {
                case SIDO -> sidoName;
                case SIGUNGU -> space < 0 ? fullName : fullName.substring(space + 1);
                case DONG -> row.getLegalDongName();
            };
            this.parentName = switch (unit) {
                case SIDO -> null;
                case SIGUNGU -> sigunguName == null ? null : sidoName;
                case DONG -> sigunguName;
            };
        }

        private void add(DongAggregateRow row) {
            buildingCount += row.getBuildingCount();
            latitudeSum = latitudeSum.add(row.getLatitudeSum());
            longitudeSum = longitudeSum.add(row.getLongitudeSum());
        }

        private RegionAggregate toAggregate() {
            BigDecimal count = BigDecimal.valueOf(buildingCount);
            return new RegionAggregate(unit, code, name, parentName, buildingCount,
                    latitudeSum.divide(count, 6, RoundingMode.HALF_UP),
                    longitudeSum.divide(count, 6, RoundingMode.HALF_UP));
        }
    }
}

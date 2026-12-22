package com.realestate.transaction.service;

import com.realestate.transaction.domain.Building;
import com.realestate.transaction.domain.BuildingMap;
import com.realestate.transaction.dto.BuildingBoundaryResponse;
import com.realestate.transaction.dto.BuildingDetailResponse;
import com.realestate.transaction.dto.MapMarkerResponse;
import com.realestate.transaction.dto.RegionSummaryResponse;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.dto.TradeResponse;
import com.realestate.transaction.exception.BuildingNotFoundException;
import com.realestate.transaction.repository.BuildingMapRepository;
import com.realestate.transaction.repository.BuildingMapRepository.DongAggregateRow;
import com.realestate.transaction.repository.BuildingMapRepository.DongAreaBandRow;
import com.realestate.transaction.repository.BuildingRepository;
import com.realestate.transaction.repository.SaleTransactionRepository;
import com.realestate.transaction.repository.SaleTransactionRepository.AreaPriceRow;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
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
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BuildingService {

    private final BuildingRepository buildingRepository;
    private final SaleTransactionRepository saleTransactionRepository;
    private final BuildingMapRepository buildingMapRepository;

    /** 거래 목록 한 번에 돌려주는 최대 건수 */
    private static final int MAX_TRADE_LIMIT = 1000;

    /**
     * 지도 마커 목록. 좌표가 사각형 범위(남서·북동 꼭짓점) 안에 있는 단지를 돌려주고,
     * 단지마다 전용면적별 거래 요약을 붙인다. 범위 검증은 부르는 쪽에서 한다.
     */
    public List<MapMarkerResponse> findMapMarkers(
            BigDecimal southLatitude, BigDecimal westLongitude, BigDecimal northLatitude, BigDecimal eastLongitude) {
        List<BuildingMap> maps = buildingMapRepository.findInBounds(southLatitude, westLongitude, northLatitude, eastLongitude);
        if (maps.isEmpty()) {
            return List.of();
        }
        List<Long> buildingIds = maps.stream().map(BuildingMap::getBuildingId).toList();

        Map<Long, Building> buildingById = buildingRepository.findAllById(buildingIds)
                .stream()
                .collect(Collectors.toMap(Building::getId, Function.identity()));
        Map<Long, List<MapMarkerResponse.AreaPrice>> areaPricesByBuilding = saleTransactionRepository
                .findAreaPricesByBuildingIds(buildingIds)
                .stream()
                .collect(Collectors.groupingBy(AreaPriceRow::getBuildingId, Collectors.mapping(
                        row -> new MapMarkerResponse.AreaPrice(
                                row.getExclusiveArea(), row.getDealCount(), Math.round(row.getAvgAmount().doubleValue()),
                                row.getLastYearMonth(), row.getLastDealCount()),
                        Collectors.toList())));

        return maps.stream()
                .map(map -> MapMarkerResponse.of(
                        buildingById.get(map.getBuildingId()), map, areaPricesByBuilding.get(map.getBuildingId())))
                .toList();
    }

    /**
     * 지역 요약 목록. 법정동별 집계를 unit 에 맞게 더한다. 가격은 오늘부터 1년 전까지의 거래를 쓴다.
     * 가격은 그 지역에서 세대수가 가장 많은 평형대의 값이다 (RegionSummaryResponse 참고).
     * 지역 수가 정해져 있어(시도 3, 시군구 82, 법정동 1,055) 범위 없이 전부 돌려준다.
     */
    public List<RegionSummaryResponse> findRegionSummaries(RegionUnit unit) {
        Map<String, RegionSum> sums = new LinkedHashMap<>();
        for (DongAggregateRow row : buildingMapRepository.findDongAggregates()) {
            // 시군구 이름은 "서울특별시 강남구", "경기도 수원시 장안구" 모양이라 첫 칸이 시도 이름이다
            String fullName = row.getSigunguName() == null ? row.getSigunguCode() : row.getSigunguName();
            int space = fullName.indexOf(' ');
            String sidoName = space < 0 ? fullName : fullName.substring(0, space);
            String sigunguName = space < 0 ? fullName : fullName.substring(space + 1);
            String code = switch (unit) {
                case SIDO -> row.getSigunguCode().substring(0, 2);
                case SIGUNGU -> row.getSigunguCode();
                case DONG -> row.getSigunguCode() + row.getLegalDongCode();
            };
            String name = switch (unit) {
                case SIDO -> sidoName;
                case SIGUNGU -> sigunguName;
                case DONG -> row.getLegalDongName();
            };
            sums.computeIfAbsent(code, key -> new RegionSum(name)).add(row);
        }
        for (DongAreaBandRow row : buildingMapRepository.findDongAreaBands(LocalDate.now().minusYears(1))) {
            String code = switch (unit) {
                case SIDO -> row.getSigunguCode().substring(0, 2);
                case SIGUNGU -> row.getSigunguCode();
                case DONG -> row.getSigunguCode() + row.getLegalDongCode();
            };
            RegionSum sum = sums.get(code);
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

    /** 지역 하나로 더해 가는 값. */
    private static final class RegionSum {
        private final String name;
        private long buildingCount;
        private BigDecimal latitudeSum = BigDecimal.ZERO;
        private BigDecimal longitudeSum = BigDecimal.ZERO;
        /** 평형대 → 세대수, 가격 있는 단지 수, 단지별 평균가의 합 */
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

        /** 최근 거래가 있는 평형대 중 세대수가 가장 많은 것. 세대수가 같으면 거래한 단지가 많은 쪽, 그다음은 작은 평형. */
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

    /** 단지 경계를 조회한다. 경계가 없으면 boundary 가 null. */
    public BuildingBoundaryResponse findBuildingBoundary(Long id) {
        checkBuildingExists(id);

        return new BuildingBoundaryResponse(buildingMapRepository.findBoundaryByBuildingId(id));
    }

    /** 단지 상세정보를 조회한다. 전용면적 목록은 실거래에서 모은다. */
    public BuildingDetailResponse findBuildingDetail(Long id) {
        Building building = buildingRepository.findById(id)
                .orElseThrow(() -> new BuildingNotFoundException(id));
        List<BigDecimal> exclusiveAreas = saleTransactionRepository.findDistinctAreasByBuildingId(id);

        String regionName = buildingRepository.findRegionName(building.getSigunguCode()).orElse(null);

        List<BuildingDetailResponse.AreaType> areaTypes = buildingRepository.findAreaTypes(id).stream()
                .map(row -> new BuildingDetailResponse.AreaType(row.getExclusiveArea(), row.getSupplyArea(), row.getHouseholdCount()))
                .toList();
        if (!matchesTrades(areaTypes, exclusiveAreas, building.getHouseholdCount())) {
            areaTypes = List.of();
        }

        BuildingMap map = buildingMapRepository.findById(id).orElse(null);

        return BuildingDetailResponse.of(building, regionName, exclusiveAreas, areaTypes,
                map == null ? null : map.getLatitude(), map == null ? null : map.getLongitude());
    }

    /**
     * 대장의 평형을 실거래 전용면적에 붙여 보여 줄 만한지.
     * 오래된 단지는 대장의 전용면적이 실거래와 전혀 다르게 적혀 있어서 (은마는 실거래 76·84㎡, 대장 92~108㎡),
     * 1㎡ 안에서 맞는 평형이 몇 세대뿐인 자투리 줄만 남는다. 그대로 보여 주면 4,424세대 단지의 76㎡ 가 14세대로 나온다.
     * 실거래 면적에 맞는 평형의 세대수 합이 단지 세대수의 절반이 안 되면 맞지 않는 것으로 본다.
     * 단지 세대수를 모르면 견줄 수 없으므로 그대로 둔다.
     */
    static boolean matchesTrades(List<BuildingDetailResponse.AreaType> areaTypes, List<BigDecimal> exclusiveAreas,
                                 Integer householdCount) {
        if (householdCount == null || areaTypes.isEmpty()) {
            return true;
        }
        long matched = areaTypes.stream()
                .filter(type -> exclusiveAreas.stream().anyMatch(
                        area -> area.subtract(type.exclusiveArea()).abs().compareTo(BigDecimal.ONE) < 0))
                .mapToLong(BuildingDetailResponse.AreaType::householdCount)
                .sum();
        return matched * 2 >= householdCount;
    }

    /** 단지의 최근 거래를 계약일 최신순으로 limit 건 조회한다. limit 은 1~1000 으로 맞춘다. */
    public List<TradeResponse> findRecentTrades(Long id, int limit) {
        checkBuildingExists(id);
        int size = Math.clamp(limit, 1, MAX_TRADE_LIMIT);

        return saleTransactionRepository.findByBuildingIdOrderByDealDateDescIdDesc(id, PageRequest.of(0, size))
                .stream()
                .map(TradeResponse::from)
                .toList();
    }

    private void checkBuildingExists(Long id) {
        if (!buildingRepository.existsById(id)) {
            throw new BuildingNotFoundException(id);
        }
    }
}

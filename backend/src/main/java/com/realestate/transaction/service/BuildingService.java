package com.realestate.transaction.service;

import com.realestate.transaction.domain.Building;
import com.realestate.transaction.domain.BuildingMap;
import com.realestate.transaction.dto.BuildingBoundaryResponse;
import com.realestate.transaction.dto.BuildingDetailResponse;
import com.realestate.transaction.dto.BuildingSummaryResponse;
import com.realestate.transaction.dto.DongResponse;
import com.realestate.transaction.dto.MapMarkerResponse;
import com.realestate.transaction.dto.MonthlyPriceResponse;
import com.realestate.transaction.dto.RegionBoundaryResponse;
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
import com.realestate.transaction.repository.SaleTransactionRepository.LatestTradeRow;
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

    // 일단 지금은 강남구만
    private static final String GANGNAM_SIGUNGU_CODE = "11680";

    /** 거래 목록 한 번에 돌려주는 최대 건수 */
    private static final int MAX_TRADE_LIMIT = 1000;

    /** 단지가 있는 법정동과 동별 단지 수를 조회한다. 가나다순(유니코드 순서). */
    public List<DongResponse> findDongs() {
        return buildingRepository.countBySigunguCodeGroupByLegalDongName(GANGNAM_SIGUNGU_CODE)
                .stream()
                .map(DongResponse::from)
                .sorted(Comparator.comparing(DongResponse::legalDongName))
                .toList();
    }

    /** 읍면동 이름으로 단지 목록을 조회한다. 이름 가나다순이고, 단지마다 해제되지 않은 최근 거래 1건을 붙인다. */
    public List<BuildingSummaryResponse> findBuildings(String legalDongName) {
        List<Building> buildings = buildingRepository.findBySigunguCodeAndLegalDongName(GANGNAM_SIGUNGU_CODE, legalDongName);
        Map<Long, LatestTradeRow> latestByBuilding = saleTransactionRepository
                .findLatestTradesByDong(GANGNAM_SIGUNGU_CODE, legalDongName)
                .stream()
                .collect(Collectors.toMap(LatestTradeRow::getBuildingId, Function.identity()));

        return buildings.stream()
                .sorted(Comparator.comparing(Building::getName))
                .map(building -> BuildingSummaryResponse.of(building, latestByBuilding.get(building.getId())))
                .toList();
    }

    /**
     * 지도 마커 목록. 좌표가 사각형 범위(남서·북동 꼭짓점) 안에 있는 단지를 돌려주고,
     * 단지마다 해제되지 않은 최근 거래 1건과 전용면적별 거래 요약을 붙인다. 범위 검증은 부르는 쪽에서 한다.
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
        Map<Long, LatestTradeRow> latestByBuilding = saleTransactionRepository
                .findLatestTradesByBuildingIds(buildingIds)
                .stream()
                .collect(Collectors.toMap(LatestTradeRow::getBuildingId, Function.identity()));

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
                        buildingById.get(map.getBuildingId()), map, latestByBuilding.get(map.getBuildingId()),
                        areaPricesByBuilding.get(map.getBuildingId())))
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

        return sums.entrySet().stream()
                .map(entry -> entry.getValue().toResponse(unit, entry.getKey()))
                .sorted(Comparator.comparing(RegionSummaryResponse::code))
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

        private RegionSummaryResponse toResponse(RegionUnit unit, String code) {
            BigDecimal count = BigDecimal.valueOf(buildingCount);
            Band band = representative();
            return new RegionSummaryResponse(
                    unit, code, name,
                    latitudeSum.divide(count, 6, RoundingMode.HALF_UP),
                    longitudeSum.divide(count, 6, RoundingMode.HALF_UP),
                    buildingCount,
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

        return new BuildingBoundaryResponse(id, buildingMapRepository.findBoundaryByBuildingId(id));
    }

    /** 지도 강조선에 쓸 지역 경계. 지금은 강남구와 그 법정동. */
    public List<RegionBoundaryResponse> findRegionBoundaries() {
        return buildingMapRepository.findRegionBoundariesBySigungu(GANGNAM_SIGUNGU_CODE)
                .stream()
                .map(RegionBoundaryResponse::from)
                .toList();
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

        BuildingMap map = buildingMapRepository.findById(id).orElse(null);

        return BuildingDetailResponse.of(building, regionName, exclusiveAreas, areaTypes,
                map == null ? null : map.getLatitude(), map == null ? null : map.getLongitude());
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

    /** 단지의 월별·전용면적별 평균 거래가를 조회한다. 해제된 거래는 뺀다. */
    public List<MonthlyPriceResponse> findMonthlyPrices(Long id) {
        checkBuildingExists(id);

        return saleTransactionRepository.findMonthlyPrices(id)
                .stream()
                .map(MonthlyPriceResponse::from)
                .toList();
    }

    private void checkBuildingExists(Long id) {
        if (!buildingRepository.existsById(id)) {
            throw new BuildingNotFoundException(id);
        }
    }
}

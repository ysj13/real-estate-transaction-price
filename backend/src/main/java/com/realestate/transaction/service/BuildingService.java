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
import com.realestate.transaction.dto.TradeResponse;
import com.realestate.transaction.exception.BuildingNotFoundException;
import com.realestate.transaction.repository.BuildingMapRepository;
import com.realestate.transaction.repository.BuildingRepository;
import com.realestate.transaction.repository.SaleTransactionRepository;
import com.realestate.transaction.repository.SaleTransactionRepository.AreaPriceRow;
import com.realestate.transaction.repository.SaleTransactionRepository.LatestTradeRow;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;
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

    /** 지도 마커 목록. 좌표가 있는 단지만 돌려주고, 단지마다 해제되지 않은 최근 거래 1건과 전용면적별 거래 요약을 붙인다. */
    public List<MapMarkerResponse> findMapMarkers() {
        List<BuildingMap> maps = buildingMapRepository.findBySigunguCode(GANGNAM_SIGUNGU_CODE);
        Map<Long, Building> buildingById = buildingRepository
                .findAllById(maps.stream().map(BuildingMap::getBuildingId).toList())
                .stream()
                .collect(Collectors.toMap(Building::getId, Function.identity()));
        Map<Long, LatestTradeRow> latestByBuilding = saleTransactionRepository
                .findLatestTradesBySigungu(GANGNAM_SIGUNGU_CODE)
                .stream()
                .collect(Collectors.toMap(LatestTradeRow::getBuildingId, Function.identity()));

        Map<Long, List<MapMarkerResponse.AreaPrice>> areaPricesByBuilding = saleTransactionRepository
                .findAreaPricesBySigungu(GANGNAM_SIGUNGU_CODE)
                .stream()
                .collect(Collectors.groupingBy(AreaPriceRow::getBuildingId, Collectors.mapping(
                        row -> new MapMarkerResponse.AreaPrice(
                                row.getExclusiveArea(), row.getDealCount(), Math.round(row.getAvgAmount().doubleValue())),
                        Collectors.toList())));

        return maps.stream()
                .map(map -> MapMarkerResponse.of(
                        buildingById.get(map.getBuildingId()), map, latestByBuilding.get(map.getBuildingId()),
                        areaPricesByBuilding.get(map.getBuildingId())))
                .toList();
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

        return BuildingDetailResponse.of(building, exclusiveAreas);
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

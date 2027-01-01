package com.realestate.transaction.service;

import com.realestate.transaction.domain.Building;
import com.realestate.transaction.domain.DealKind;
import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.domain.RentTransaction;
import com.realestate.transaction.domain.SaleTransaction;
import com.realestate.transaction.dto.BuildingBoundaryResponse;
import com.realestate.transaction.dto.BuildingDetailResponse;
import com.realestate.transaction.dto.BuildingPageText;
import com.realestate.transaction.dto.MapMarkerResponse;
import com.realestate.transaction.dto.RentResponse;
import com.realestate.transaction.dto.SaleResponse;
import com.realestate.transaction.exception.BuildingNotFoundException;
import com.realestate.transaction.repository.BuildingRepository;
import com.realestate.transaction.repository.MapPriceRepositories;
import com.realestate.transaction.repository.MapPriceRepository.AreaPriceRow;
import com.realestate.transaction.repository.RentTransactionRepository;
import com.realestate.transaction.repository.RentTransactionRepository.MonthlyRentRow;
import com.realestate.transaction.repository.SaleTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, timeoutString = "${query.timeout-seconds}")
public class BuildingService {

    private final BuildingRepository buildingRepository;
    private final SaleTransactionRepository saleTransactionRepository;
    private final RentTransactionRepository rentTransactionRepository;
    private final MapPriceRepositories mapPriceRepositories;

    /** 사이트 주소. 건물의 대표 주소를 적는 데 쓴다 */
    @Value("${site.origin}")
    private String siteOrigin;

    /**
     * 지도 마커 목록. 좌표가 사각형 범위(남서·북동 꼭짓점) 안에 있는 그 주거 형태들의 건물을 돌려주고,
     * 건물마다 그 거래 유형의 전용면적별 거래 요약을 붙인다 (매매·전세는 areaPrices, 월세는 monthlyRents).
     * 거래가 없는 건물도 돌려준다. 범위 검증은 부르는 쪽에서 한다.
     */
    public List<MapMarkerResponse> findMapMarkers(
            BigDecimal southLatitude, BigDecimal westLongitude, BigDecimal northLatitude, BigDecimal eastLongitude,
            Set<HousingType> housingTypes, DealKind dealKind, boolean dealtOnly) {
        Set<String> names = HousingType.names(housingTypes);
        List<Building> buildings = buildingRepository.findInBounds(
                names, southLatitude, westLongitude, northLatitude, eastLongitude);

        Map<Long, List<MapMarkerResponse.AreaPrice>> areaPricesByBuilding = Map.of();
        Map<Long, List<MapMarkerResponse.MonthlyRent>> monthlyRentsByBuilding = Map.of();
        if (dealKind == DealKind.MONTHLY_RENT) {
            monthlyRentsByBuilding = rentTransactionRepository
                    .findMonthlyRentsInBounds(names, southLatitude, westLongitude, northLatitude, eastLongitude)
                    .stream()
                    .collect(Collectors.groupingBy(MonthlyRentRow::getBuildingId, Collectors.mapping(
                            row -> new MapMarkerResponse.MonthlyRent(
                                    row.getExclusiveArea(), row.getDealCount(), row.getDeposit(), row.getMonthlyRent(),
                                    LocalDate.parse(row.getDealDate()), row.getSupplyArea(), row.getHouseholdCount()),
                            Collectors.toList())));
        } else {
            areaPricesByBuilding = mapPriceRepositories.of(dealKind)
                    .findAreaPricesInBounds(names, southLatitude, westLongitude, northLatitude, eastLongitude)
                    .stream()
                    .collect(Collectors.groupingBy(AreaPriceRow::getBuildingId, Collectors.mapping(
                            row -> new MapMarkerResponse.AreaPrice(
                                    row.getExclusiveArea(), row.getDealCount(), Math.round(row.getAvgAmount().doubleValue()),
                                    row.getLastYearMonth(), row.getLastDealCount(), row.getSupplyArea(), row.getHouseholdCount()),
                            Collectors.toList())));
        }
        Map<Long, List<MapMarkerResponse.AreaPrice>> areaPrices = areaPricesByBuilding;
        Map<Long, List<MapMarkerResponse.MonthlyRent>> monthlyRents = monthlyRentsByBuilding;

        return buildings.stream()
                .filter(building -> !dealtOnly || areaPrices.containsKey(building.getId()) || monthlyRents.containsKey(building.getId()))
                .map(building -> MapMarkerResponse.of(building, areaPrices.get(building.getId()), monthlyRents.get(building.getId())))
                .toList();
    }

    /** 건물 경계를 조회한다. 경계가 없으면 boundary 가 null. */
    public BuildingBoundaryResponse findBuildingBoundary(Long id) {
        checkBuildingExists(id);

        return new BuildingBoundaryResponse(buildingRepository.findBoundaryById(id));
    }

    /** 건물 상세정보를 조회한다. 전용면적 목록은 실거래에서 모은다. */
    public BuildingDetailResponse findBuildingDetail(Long id) {
        Building building = buildingRepository.findById(id)
                .orElseThrow(() -> new BuildingNotFoundException(id));
        List<BigDecimal> exclusiveAreas = saleTransactionRepository.findDistinctAreasByBuildingId(id);

        String regionName = buildingRepository.findRegionName(building.getSigunguCode()).orElse(null);

        List<BuildingDetailResponse.AreaType> areaTypes = buildingRepository.findAreaTypes(id).stream()
                .map(row -> new BuildingDetailResponse.AreaType(row.getExclusiveArea(), row.getSupplyArea(), row.getHouseholdCount()))
                .toList();

        return BuildingDetailResponse.of(building, regionName, exclusiveAreas, areaTypes,
                matchesTrades(areaTypes, exclusiveAreas, building.getHouseholdCount()));
    }

    /** 건물 화면의 제목과 설명을 만든다. 최근 거래는 해제되지 않은 매매가 먼저고, 매매가 없으면 전세·월세다. */
    public BuildingPageText findPageText(Long id) {
        Building building = buildingRepository.findById(id)
                .orElseThrow(() -> new BuildingNotFoundException(id));
        String regionName = buildingRepository.findRegionName(building.getSigunguCode()).orElse(null);
        SaleTransaction latestSale = saleTransactionRepository
                .findFirstByBuildingIdAndCanceledFalseOrderByDealDateDescIdDesc(id).orElse(null);
        RentTransaction latestRent = latestSale != null ? null
                : rentTransactionRepository.findFirstByBuildingIdOrderByDealDateDescIdDesc(id).orElse(null);

        return BuildingPageText.of(building, regionName, latestSale, latestRent, siteOrigin);
    }

    /**
     * 대장의 평형별 세대수를 실거래 전용면적에 붙여 보여 줄 만한지. 공급면적은 이것과 상관없이 쓴다 (한 집의 값이라 세대수가 맞지 않아도 옳다).
     * 오래된 단지는 대장의 전용면적이 실거래와 전혀 다르게 적혀 있어서 (은마는 실거래 76·84㎡, 대장 92~108㎡),
     * 1㎡ 안에서 맞는 평형이 몇 세대뿐인 자투리 줄만 남는다. 그대로 보여 주면 4,424세대 단지의 76㎡ 가 14세대로 나온다.
     * 실거래 면적에 맞는 평형의 세대수 합이 단지 세대수의 절반이 안 되면 맞지 않는 것으로 본다.
     * 단지 세대수를 모르거나 거래가 없으면 견줄 수 없으므로 그대로 둔다.
     */
    static boolean matchesTrades(List<BuildingDetailResponse.AreaType> areaTypes, List<BigDecimal> exclusiveAreas,
                                 Integer householdCount) {
        if (householdCount == null || areaTypes.isEmpty() || exclusiveAreas.isEmpty()) {
            return true;
        }
        long matched = areaTypes.stream()
                .filter(type -> exclusiveAreas.stream().anyMatch(
                        area -> area.subtract(type.exclusiveArea()).abs().compareTo(BigDecimal.ONE) < 0))
                .mapToLong(BuildingDetailResponse.AreaType::householdCount)
                .sum();
        return matched * 2 >= householdCount;
    }

    /** 건물의 매매 거래를 계약일 최신순으로 모두 조회한다. */
    public List<SaleResponse> findSales(Long id) {
        checkBuildingExists(id);

        return saleTransactionRepository.findByBuildingIdOrderByDealDateDescIdDesc(id)
                .stream()
                .map(SaleResponse::from)
                .toList();
    }

    /** 건물의 전세·월세 거래를 계약일 최신순으로 모두 조회한다. */
    public List<RentResponse> findRents(Long id) {
        checkBuildingExists(id);
        return rentTransactionRepository.findByBuildingIdOrderByDealDateDescIdDesc(id)
                .stream()
                .map(RentResponse::from)
                .toList();
    }

    private void checkBuildingExists(Long id) {
        if (!buildingRepository.existsById(id)) {
            throw new BuildingNotFoundException(id);
        }
    }
}

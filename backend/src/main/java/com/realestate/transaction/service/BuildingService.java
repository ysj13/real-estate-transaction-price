package com.realestate.transaction.service;

import com.realestate.transaction.domain.Building;
import com.realestate.transaction.dto.BuildingDetailResponse;
import com.realestate.transaction.dto.BuildingSummaryResponse;
import com.realestate.transaction.dto.MonthlyPriceResponse;
import com.realestate.transaction.dto.TradeResponse;
import com.realestate.transaction.exception.BuildingNotFoundException;
import com.realestate.transaction.repository.BuildingRepository;
import com.realestate.transaction.repository.SaleTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BuildingService {

    private final BuildingRepository buildingRepository;
    private final SaleTransactionRepository saleTransactionRepository;

    // 일단 지금은 강남구만
    private static final String GANGNAM_SGG_CD = "11680";

    /** 거래 목록 한 번에 돌려주는 최대 건수 */
    private static final int MAX_TRADE_LIMIT = 100;

    /** 읍면동 이름으로 단지 목록을 조회한다. */
    public List<BuildingSummaryResponse> findBuildings(String umdNm) {
        List<Building> buildings = buildingRepository.findBySggCdAndUmdNmOrderByName(GANGNAM_SGG_CD, umdNm);

        return buildings.stream()
                .map(BuildingSummaryResponse::from)
                .toList();
    }

    /** 단지 상세정보를 조회한다. 전용면적 목록은 실거래에서 모은다. */
    public BuildingDetailResponse findBuildingDetail(Long id) {
        Building building = buildingRepository.findById(id)
                .orElseThrow(() -> new BuildingNotFoundException(id));
        List<BigDecimal> areas = saleTransactionRepository.findDistinctAreasByBuildingId(id);

        return BuildingDetailResponse.of(building, areas);
    }

    /** 단지의 최근 거래를 계약일 최신순으로 limit 건 조회한다. limit 은 1~100 으로 맞춘다. */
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

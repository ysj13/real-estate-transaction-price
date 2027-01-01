package com.realestate.transaction.service;

import com.realestate.transaction.domain.DealKind;
import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.RegionSummaryResponse;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.repository.MapPriceRepositories;
import com.realestate.transaction.repository.MapPriceRepository.RegionPriceRow;
import com.realestate.transaction.service.RegionAggregates.RegionAggregate;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 지역(시도, 시군구, 법정동)마다 대표 평형대와 가격을 붙인다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, timeoutString = "${query.region-summary-timeout-seconds}")
public class RegionSummaryService {

    private final RegionAggregates regionAggregates;
    private final MapPriceRepositories mapPriceRepositories;

    /**
     * 지역 요약 목록. 지역 코드 순서로 돌려준다.
     * 가격은 그 지역에서 세대수가 가장 많은 평형대의 값이고, 그 거래 유형의 오늘부터 1년 전까지의 거래를 쓴다 (RegionSummaryResponse 참고).
     * 지역 수가 정해져 있어(수도권은 시도 3, 시군구 80여 개, 법정동 1천여 개) 범위 없이 전부 돌려준다.
     * 결과는 조건(단위, 주거 형태, 거래 유형)마다 메모리에 잠깐 담아 두고 다시 쓴다. 같은 조건이 동시에 여러 번 와도 계산은 한 번만 한다.
     */
    @Cacheable(cacheNames = "regionSummaries", sync = true)
    public List<RegionSummaryResponse> findRegionSummaries(RegionUnit unit, Set<HousingType> housingTypes, DealKind dealKind) {
        Map<String, RegionPriceRow> prices = new HashMap<>();
        for (RegionPriceRow row : mapPriceRepositories.of(dealKind).findRegionPrices(
                HousingType.names(housingTypes), LocalDate.now().minusYears(1), RegionAggregates.codeLength(unit))) {
            prices.put(row.getRegionCode(), row);
        }
        return regionAggregates.findAll(unit, housingTypes).stream()
                .map(region -> toResponse(region, prices.get(region.code())))
                .toList();
    }

    /** price 는 그 지역에 최근 거래가 없으면 null 이다. */
    private static RegionSummaryResponse toResponse(RegionAggregate region, RegionPriceRow price) {
        return new RegionSummaryResponse(
                region.unit(), region.name(), region.latitude(), region.longitude(),
                price == null ? null : price.getArea(),
                price == null ? null : price.getAverageAmount());
    }
}

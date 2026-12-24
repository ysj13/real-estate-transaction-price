package com.realestate.transaction.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.realestate.transaction.dto.BuildingDetailResponse.AreaType;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class BuildingServiceAreaTypeTest {

    private static final List<BigDecimal> TRADED = List.of(new BigDecimal("76.79"), new BigDecimal("84.43"));

    @Test
    void 실거래_면적에_맞는_평형이_단지_세대수의_절반이_안_되면_맞지_않는_것으로_본다() {
        // 은마: 실거래는 76·84㎡ 인데 대장은 대부분 92~108㎡ 로 적혀 있다
        List<AreaType> types = List.of(type("76.79", 13), type("84.43", 10), type("94.76", 836), type("95.18", 972));

        assertThat(BuildingService.matchesTrades(types, TRADED, 4424)).isFalse();
    }

    @Test
    void 실거래_면적에_맞는_평형이_절반_이상이면_맞는_것으로_본다() {
        List<AreaType> types = List.of(type("76.50", 300), type("84.90", 200), type("114.00", 400));

        assertThat(BuildingService.matchesTrades(types, TRADED, 900)).isTrue();
    }

    @Test
    void 단지_세대수를_모르면_그대로_둔다() {
        assertThat(BuildingService.matchesTrades(List.of(type("94.76", 836)), TRADED, null)).isTrue();
    }

    @Test
    void 거래가_없으면_견줄_수_없으므로_그대로_둔다() {
        assertThat(BuildingService.matchesTrades(List.of(type("37.50", 360), type("62.92", 30)), List.of(), 478)).isTrue();
    }

    private static AreaType type(String exclusiveArea, int householdCount) {
        return new AreaType(new BigDecimal(exclusiveArea), null, householdCount);
    }
}

package com.realestate.transaction.register;

import static org.assertj.core.api.Assertions.assertThat;

import com.realestate.transaction.register.AreaTypeSummary.AreaType;
import java.util.List;
import org.junit.jupiter.api.Test;

class AreaTypeSummaryTest {

    @Test
    void 전용면적이_같은_호를_모아_세대수를_세고_가장_흔한_공급면적을_고른다() {
        List<AreaType> types = AreaTypeSummary.of(List.of(
                new double[] {84.86, 30.55},
                new double[] {84.86, 30.55},
                new double[] {84.86, 31.10},
                new double[] {59.92, 26.13}));

        assertThat(types).hasSize(2);
        assertThat(types.get(0).exclusiveArea().toString()).isEqualTo("59.92");
        assertThat(types.get(0).householdCount()).isEqualTo(1);
        assertThat(types.get(1).householdCount()).isEqualTo(3);
        assertThat(types.get(1).supplyArea().toString()).isEqualTo("115.41");
    }

    @Test
    void 전용면적이_없는_호는_세지_않는다() {
        assertThat(AreaTypeSummary.of(List.of(new double[] {0, 12.5}))).isEmpty();
    }

    @Test
    void 주택_한_호로_볼_수_없는_전용면적은_세지_않는다() {
        assertThat(AreaTypeSummary.of(List.of(new double[] {0.06, 0}, new double[] {84978, 0}))).isEmpty();
    }

    @Test
    void 주거공용을_가려내지_못했으면_공급면적을_비운다() {
        List<AreaType> types = AreaTypeSummary.of(List.of(
                new double[] {84.0, 0},
                new double[] {59.0, 1.0},
                new double[] {40.0, 60.0}));

        assertThat(types).extracting(AreaType::supplyArea).containsOnlyNulls();
        assertThat(types).extracting(AreaType::householdCount).containsExactly(1, 1, 1);
    }
}

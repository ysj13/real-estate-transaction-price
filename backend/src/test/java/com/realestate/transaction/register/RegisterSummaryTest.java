package com.realestate.transaction.register;

import static org.assertj.core.api.Assertions.assertThat;

import com.realestate.transaction.register.RegisterRows.Recap;
import com.realestate.transaction.register.RegisterRows.Title;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class RegisterSummaryTest {

    private static final String PNU = "0000000000100010000";
    private static final LocalDate DAY = LocalDate.of(2010, 3, 2);

    private static Title dong(String name, int households, int parking) {
        return new Title(PNU, name, households, parking, new BigDecimal("20.5"), new BigDecimal("249.9"), DAY);
    }

    @Test
    void 총괄표제부가_있으면_그_값을_쓴다() {
        Recap recap = new Recap(PNU, 135, 2, 166, new BigDecimal("18"), new BigDecimal("230"), DAY.minusDays(1));
        // 표제부의 세대수 합(270)이 총괄표제부(135)와 달라도 총괄표제부를 따른다
        List<Title> titles = List.of(dong("101동", 135, 0), dong("102동", 135, 0));

        RegisterSummary summary = RegisterSummary.of(List.of(recap), titles);

        assertThat(summary.householdCount()).isEqualTo(135);
        assertThat(summary.dongCount()).isEqualTo(2);
        assertThat(summary.parkingCount()).isEqualTo(166);
        assertThat(summary.coverageRatio()).isEqualByComparingTo("18");
        assertThat(summary.floorAreaRatio()).isEqualByComparingTo("230");
        assertThat(summary.approvedDate()).isEqualTo(DAY.minusDays(1));
    }

    @Test
    void 총괄표제부가_없으면_동별_표제부로_채운다() {
        List<Title> titles = List.of(
                dong("101동", 36, 0), dong("102동", 60, 0), dong("지하주차장", 0, 0),
                new Title(PNU, "103동", 30, 0, null, null, DAY.minusYears(1)));

        RegisterSummary summary = RegisterSummary.of(List.of(), titles);

        assertThat(summary.householdCount()).isEqualTo(126);
        assertThat(summary.dongCount()).isEqualTo(3);
        assertThat(summary.parkingCount()).isNull();
        assertThat(summary.floorAreaRatio()).isEqualByComparingTo("249.9");
        assertThat(summary.approvedDate()).isEqualTo(DAY.minusYears(1));
    }

    @Test
    void 동마다_같은_주차대수가_적혀_있으면_한_번만_센다() {
        RegisterSummary summary = RegisterSummary.of(List.of(),
                List.of(dong("101동", 36, 316), dong("102동", 60, 316), dong("지하주차장", 0, 0)));

        assertThat(summary.parkingCount()).isEqualTo(316);
    }

    @Test
    void 동마다_주차대수가_다르면_더한다() {
        RegisterSummary summary = RegisterSummary.of(List.of(), List.of(dong("101동", 36, 40), dong("102동", 60, 55)));

        assertThat(summary.parkingCount()).isEqualTo(95);
    }

    @Test
    void 총괄표제부의_세대수가_0이면_표제부로_채운다() {
        Recap recap = new Recap(PNU, 0, 5, 0, null, null, null);

        RegisterSummary summary = RegisterSummary.of(List.of(recap), List.of(dong("", 40, 12), dong("", 40, 12)));

        assertThat(summary.householdCount()).isEqualTo(80);
        assertThat(summary.dongCount()).isEqualTo(2);
        assertThat(summary.parkingCount()).isEqualTo(12);
    }

    @Test
    void 있을_수_없는_값은_비운다() {
        Recap recap = new Recap(PNU, 226, 5, 3164, new BigDecimal("175.04"), new BigDecimal("5840.79"),
                LocalDate.now().plusYears(5));

        RegisterSummary summary = RegisterSummary.of(List.of(recap), List.of());

        assertThat(summary.householdCount()).isEqualTo(226);
        assertThat(summary.parkingCount()).isNull();
        assertThat(summary.coverageRatio()).isNull();
        assertThat(summary.floorAreaRatio()).isNull();
        assertThat(summary.approvedDate()).isNull();
    }

    @Test
    void 대장에_줄이_없으면_비어_있다() {
        assertThat(RegisterSummary.of(List.of(), List.of()).isEmpty()).isTrue();
    }
}

package com.realestate.transaction.register;

import static org.assertj.core.api.Assertions.assertThat;

import com.realestate.transaction.register.RegisterRows.Recap;
import com.realestate.transaction.register.RegisterRows.Title;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class RegisterRowsTest {

    /** 2026년 11월분 총괄표제부 파일의 한 줄 (대구 달성군). */
    private static final String RECAP_LINE = "1000000000000004052716|1|일반|1|총괄표제부|1|신대장|대구광역시 달성군 하빈면 봉촌리 705-1번지"
            + "|대구광역시 달성군 하빈남로 331-35 (하빈면 봉촌리)||27710|33029|0|0705|0001||||0|277103148043|33001|0|331|35"
            + "|2061|397.6|19.29|397.6|397.6|19.29|03000|제1종근린생활시설|제1종근린생활시설(소매점)|0|0|2|0|0|3|0|0|0|0|0|0|3|37.5"
            + "|20240115|20240415|20240715|2024|3480343|종합민원과|1101|1101|0||0|0||0||0|20240716";

    /** 2026년 11월분 표제부 파일의 한 줄 (서울 종로구). */
    private static final String TITLE_LINE = "1002116991|1|일반|2|일반건축물|서울특별시 종로구 창신동 583-52번지|서울특별시 종로구 창신길 68 (창신동)"
            + "||11110|17400|0|0583|0052||||0|111104100453|17401|0|68|||0|주건축물|74.4|42.21|56.73|163.95|121.74|163.63"
            + "|21|철근콘크리트구조|철근콘크리트라멘조|01000|단독주택|주택, 점포|10|(철근)콘크리트|스라브|0|1|0|3|1|0|0|0|0|163.95"
            + "|0|0|0|0|2|0|1|0|||19810506||||||0||0|0||0||0|20220813|0|";

    @Test
    void 총괄표제부_한_줄에서_단지_값을_읽는다() {
        Recap recap = Recap.parse(RECAP_LINE.split("\\|", -1));

        assertThat(recap.pnu()).isEqualTo("2771033029107050001");
        assertThat(recap.householdCount()).isZero();
        assertThat(recap.mainBuildings()).isEqualTo(2);
        assertThat(recap.parkingCount()).isEqualTo(3);
        assertThat(recap.coverageRatio()).isEqualByComparingTo("19.29");
        assertThat(recap.floorAreaRatio()).isEqualByComparingTo("19.29");
        assertThat(recap.approvedDate()).isEqualTo(LocalDate.of(2024, 7, 15));
    }

    @Test
    void 표제부_한_줄에서_동_값을_읽고_주차대수는_네_가지를_더한다() {
        Title title = Title.parse(TITLE_LINE.split("\\|", -1));

        assertThat(title.pnu()).isEqualTo("1111017400105830052");
        assertThat(title.dongName()).isEmpty();
        assertThat(title.householdCount()).isZero();
        assertThat(title.parkingCount()).isEqualTo(3);
        assertThat(title.coverageRatio()).isEqualByComparingTo("56.73");
        assertThat(title.floorAreaRatio()).isEqualByComparingTo("163.63");
        assertThat(title.approvedDate()).isEqualTo(LocalDate.of(1981, 5, 6));
    }

    @Test
    void 열이_모자란_줄은_버린다() {
        assertThat(Recap.parse("a|b|c".split("\\|", -1))).isNull();
        assertThat(Title.parse("a|b|c".split("\\|", -1))).isNull();
    }

    @Test
    void 산_번지는_PNU_열한째_자리가_2다() {
        assertThat(RegisterRows.pnuOf("11680", "10300", "1", "0012", "0000")).isEqualTo("1168010300200120000");
        assertThat(RegisterRows.pnuOf("11680", "10300", "", "0012", "0000")).isNull();
    }

    @Test
    void 대지_구분이_9인_줄은_PNU를_만들지_않는다() {
        assertThat(RegisterRows.pnuOf("11215", "10400", "9", "0119", "0000")).isNull();
    }

    @Test
    void 없는_날짜와_자리수를_넘는_비율은_비운다() {
        assertThat(RegisterRows.date("19930000")).isNull();
        assertThat(RegisterRows.date(" ")).isNull();
        assertThat(RegisterRows.ratio("0")).isNull();
        assertThat(RegisterRows.ratio("1234567.5")).isNull();
        assertThat(RegisterRows.count("")).isZero();
    }
}

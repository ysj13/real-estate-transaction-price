package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.realestate.transaction.collection.TradeApplyService.ApplyResult;
import com.realestate.transaction.domain.HousingType;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 원본을 거래 테이블에 반영하는지 개발 DB 에서 확인한다. 테스트가 끝나면 되돌린다.
 * 실제 자료와 섞이지 않게 없는 시군구 코드(00000)를 쓴다. 필지 번호도 00000 으로 시작한다.
 */
@SpringBootTest
@Transactional
class TradeApplyServiceTest {

    private static final String SIGUNGU_CODE = "00000";
    private static final TradeSource SOURCE = TradeSource.MOLIT_APARTMENT_TRADE;
    private static final TradeSource OFFICETEL_SOURCE = TradeSource.MOLIT_OFFICETEL_TRADE;
    private static final TradeSource RENT_SOURCE = TradeSource.MOLIT_APARTMENT_RENT;
    private static final String DEAL_YEAR_MONTH = "202610";
    private static final String PREVIOUS_YEAR_MONTH = "202609";
    private static final String APARTMENT = HousingType.APT.name();
    /** 첫 번째 테스트 항목(압구정화이트빌)의 필지 번호 */
    private static final String FIRST_PNU = "0000010700105910011";

    @Autowired
    private TradeApplyService tradeApplyService;

    @Autowired
    private RawStore rawStore;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void 필지가_맞으면_그_건물에_붙는다() {
        long buildingId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, buildingId);
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result).isEqualTo(new ApplyResult(2, 1));
        Map<String, Object> row = jdbcTemplate.queryForMap("""
                select housing_type, sigungu_code, legal_dong_name, jibun, complex_name, deal_date::text as deal_date,
                       deal_amount, exclusive_area::text as exclusive_area, floor, build_year, deal_type, is_canceled
                from sale_transaction
                where building_id = ?
                """, buildingId);
        assertThat(row).containsEntry("housing_type", "APT")
                .containsEntry("sigungu_code", "00000")
                .containsEntry("legal_dong_name", "신사동")
                .containsEntry("jibun", "591-11")
                .containsEntry("complex_name", "압구정화이트빌")
                .containsEntry("deal_date", "2026-10-02")
                .containsEntry("deal_amount", 60_000)
                .containsEntry("exclusive_area", "46.5100")
                .containsEntry("floor", 7)
                .containsEntry("build_year", 2003)
                .containsEntry("deal_type", "중개거래")
                .containsEntry("is_canceled", false);
    }

    @Test
    void 건물의_평형_가운데_전용면적이_가장_가까운_평형에_붙는다() {
        long buildingId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, buildingId);
        // 거래의 전용면적은 46.51 이다
        insertAreaType(buildingId, "46.20");
        insertAreaType(buildingId, "47.00");
        insertAreaType(buildingId, "84.90");
        saveRaw(DEAL_YEAR_MONTH, testItems());

        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(linkedAreaOf(buildingId)).isEqualTo("46.20");
    }

    @Test
    void 전용면적이_1제곱미터_안쪽인_평형이_없으면_건물에만_붙고_평형은_비운다() {
        long buildingId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, buildingId);
        insertAreaType(buildingId, "47.51");
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result).isEqualTo(new ApplyResult(2, 1));
        assertThat(linkedAreaOf(buildingId)).isNull();
    }

    @Test
    void 대표_필지가_아닌_필지의_거래도_그_건물에_붙는다() {
        long buildingId = insertBuilding(APARTMENT, "0000010700100010000");
        insertParcel("0000010700100010000", APARTMENT, buildingId);
        insertParcel(FIRST_PNU, APARTMENT, buildingId);
        saveRaw(DEAL_YEAR_MONTH, testItems());

        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(countOf("sale_transaction where building_id = " + buildingId)).isEqualTo(1);
    }

    @Test
    void 필지가_없으면_건물_없이_넣는다() {
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result).isEqualTo(new ApplyResult(2, 0));
        assertThat(countOf("sale_transaction where sigungu_code = '00000' and building_id is null")).isEqualTo(2);
    }

    @Test
    void 필지에_건물이_하나뿐이면_주거_형태가_달라도_그_건물에_붙는다() {
        // 대장은 연립·다세대인데 거래는 아파트 API 로 오는 건물. 거래의 주거 형태는 받은 API 의 것 그대로다
        String rowHouse = HousingType.ROW.name();
        long buildingId = insertBuilding(rowHouse, FIRST_PNU);
        insertParcel(FIRST_PNU, rowHouse, buildingId);
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result.linkedCount()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "select housing_type from sale_transaction where building_id = ?", String.class, buildingId))
                .isEqualTo("APT");
    }

    @Test
    void 필지에_건물이_여럿인데_주거_형태가_같은_건물도_전용면적이_맞는_건물도_없으면_붙지_않는다() {
        String rowHouse = HousingType.ROW.name();
        String officetel = HousingType.OFFI.name();
        long rowHouseId = insertBuilding(rowHouse, FIRST_PNU);
        insertParcel(FIRST_PNU, rowHouse, rowHouseId);
        long officetelId = insertBuilding(officetel, FIRST_PNU);
        insertParcel(FIRST_PNU, officetel, officetelId);
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result.linkedCount()).isZero();
        assertThat(countOf("sale_transaction where building_id in (" + rowHouseId + ", " + officetelId + ")")).isZero();
    }

    @Test
    void 필지에_건물이_여럿이고_주거_형태가_같은_건물이_없으면_전용면적이_맞는_평형을_가진_건물에_붙는다() {
        // 대장은 연립·다세대와 오피스텔인데 거래는 아파트 API 로 온다. 거래의 전용면적은 46.51 이다
        String rowHouse = HousingType.ROW.name();
        String officetel = HousingType.OFFI.name();
        long rowHouseId = insertBuilding(rowHouse, FIRST_PNU);
        insertParcel(FIRST_PNU, rowHouse, rowHouseId);
        insertAreaType(rowHouseId, "46.20");
        long officetelId = insertBuilding(officetel, FIRST_PNU);
        insertParcel(FIRST_PNU, officetel, officetelId);
        insertAreaType(officetelId, "29.80");
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result.linkedCount()).isEqualTo(1);
        assertThat(linkedAreaOf(rowHouseId)).isEqualTo("46.20");
        assertThat(countOf("sale_transaction where building_id = " + officetelId)).isZero();
    }

    @Test
    void 계약일_전에_헐린_건물에는_붙지_않는다() {
        // 거래는 2026년 10월이다
        insertClosedBuilding(APARTMENT, FIRST_PNU, "2026-09-30");
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result.linkedCount()).isZero();
    }

    @Test
    void 계약일_뒤에_헐린_건물만_있으면_그_건물에_붙고_평형은_비운다() {
        long closedId = insertClosedBuilding(APARTMENT, FIRST_PNU, "2026-11-30");
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result.linkedCount()).isEqualTo(1);
        assertThat(countOf("sale_transaction where closed_building_id = " + closedId
                + " and building_id is null and building_area_type_id is null")).isEqualTo(1);
    }

    @Test
    void 헐고_다시_지은_필지의_거래는_새_건물의_사용승인일이_계약일보다_늦으면_헐린_건물에_붙는다() {
        long closedId = insertClosedBuilding(APARTMENT, FIRST_PNU, "2026-11-30");
        long standingId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, standingId);
        approve(standingId, "2026-12-01");
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result.linkedCount()).isEqualTo(1);
        assertThat(countOf("sale_transaction where closed_building_id = " + closedId)).isEqualTo(1);
        assertThat(countOf("sale_transaction where building_id = " + standingId)).isZero();
    }

    @Test
    void 일부만_헐린_단지의_거래는_서_있는_건물의_사용승인일이_계약일보다_이르므로_서_있는_건물에_붙는다() {
        long closedId = insertClosedBuilding(APARTMENT, FIRST_PNU, "2026-11-30");
        long standingId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, standingId);
        approve(standingId, "2000-01-01");
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result.linkedCount()).isEqualTo(1);
        assertThat(countOf("sale_transaction where building_id = " + standingId)).isEqualTo(1);
        assertThat(countOf("sale_transaction where closed_building_id = " + closedId)).isZero();
    }

    @Test
    void 계약일_전에_헐린_건물과_새_건물이_있으면_사용승인일이_계약일보다_늦어도_새_건물에_붙는다() {
        insertClosedBuilding(APARTMENT, FIRST_PNU, "2024-01-01");
        long standingId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, standingId);
        approve(standingId, "2026-12-01");
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result.linkedCount()).isEqualTo(1);
        assertThat(countOf("sale_transaction where building_id = " + standingId)).isEqualTo(1);
    }

    @Test
    void 주거_형태가_같은_건물이_없으면_헐린_건물도_전용면적으로_고른다() {
        // 서 있는 것은 오피스텔, 헐린 것은 연립·다세대인데 거래는 아파트 API 로 온다. 거래의 전용면적은 46.51 이다
        long officetelId = insertBuilding(HousingType.OFFI.name(), FIRST_PNU);
        insertParcel(FIRST_PNU, HousingType.OFFI.name(), officetelId);
        insertAreaType(officetelId, "29.80");
        long closedId = insertClosedBuilding(HousingType.ROW.name(), FIRST_PNU, "2026-11-30");
        jdbcTemplate.update("insert into closed_building_area_type (closed_building_id, exclusive_area) values (?, 46.20)", closedId);
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result.linkedCount()).isEqualTo(1);
        assertThat(countOf("sale_transaction where closed_building_id = " + closedId)).isEqualTo(1);
    }

    @Test
    void 전용면적이_맞는_평형을_가진_건물이_둘이면_붙지_않는다() {
        String rowHouse = HousingType.ROW.name();
        String officetel = HousingType.OFFI.name();
        long rowHouseId = insertBuilding(rowHouse, FIRST_PNU);
        insertParcel(FIRST_PNU, rowHouse, rowHouseId);
        insertAreaType(rowHouseId, "46.20");
        long officetelId = insertBuilding(officetel, FIRST_PNU);
        insertParcel(FIRST_PNU, officetel, officetelId);
        insertAreaType(officetelId, "46.90");
        saveRaw(DEAL_YEAR_MONTH, testItems());

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result.linkedCount()).isZero();
    }

    @Test
    void 주거_형태가_같은_건물이_있으면_전용면적이_다른_건물과_맞아도_주거_형태가_같은_건물에_붙는다() {
        String officetel = HousingType.OFFI.name();
        long apartmentId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, apartmentId);
        long officetelId = insertBuilding(officetel, FIRST_PNU);
        insertParcel(FIRST_PNU, officetel, officetelId);
        insertAreaType(officetelId, "46.51");
        saveRaw(DEAL_YEAR_MONTH, testItems());

        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(countOf("sale_transaction where building_id = " + apartmentId)).isEqualTo(1);
        assertThat(countOf("sale_transaction where building_id = " + officetelId)).isZero();
    }

    @Test
    void 오피스텔_거래는_법정동_이름과_지번으로_오피스텔_건물에_붙는다() {
        String officetel = HousingType.OFFI.name();
        // 삼성동 144-1. 법정동 코드는 법정동(legal_dong)에서 이름으로 찾는다
        String pnu = "0000010500101440001";
        insertLegalDong("10500", "삼성동");
        long buildingId = insertBuilding(officetel, pnu, "삼성동");
        insertParcel(pnu, officetel, buildingId);
        long apartmentId = insertBuilding(APARTMENT, pnu, "삼성동");
        insertParcel(pnu, APARTMENT, apartmentId);
        rawStore.replace(OFFICETEL_SOURCE.name(), TradeCollectService.requestKeyOf(SIGUNGU_CODE, "202611"),
                officetelItems().stream().map(jsonMapper::writeValueAsString).toList());

        ApplyResult result = tradeApplyService.apply(OFFICETEL_SOURCE, SIGUNGU_CODE, "202611");

        assertThat(result).isEqualTo(new ApplyResult(2, 1));
        assertThat(jdbcTemplate.queryForMap(
                "select housing_type, complex_name, jibun from sale_transaction where building_id = ?", buildingId))
                .containsEntry("housing_type", "OFFI")
                .containsEntry("complex_name", "삼성동 현대위버포레 오피스텔")
                .containsEntry("jibun", "144-1");
        assertThat(countOf("sale_transaction where building_id = " + apartmentId)).isZero();
        assertThat(countOf("sale_transaction where sigungu_code = '00000' and housing_type = 'OFFI' and building_id is null"))
                .isEqualTo(1); // 역삼동은 법정동에 없는 이름이라 붙지 않는다
    }

    @Test
    void 한_API_를_반영해도_같은_시군구_같은_달의_다른_주거_형태_거래는_그대로다() {
        saveRaw(DEAL_YEAR_MONTH, testItems());
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        tradeApplyService.apply(OFFICETEL_SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(countOf("sale_transaction where sigungu_code = '00000' and housing_type = 'APT'")).isEqualTo(2);
    }

    @Test
    void 필지_번호를_만들_수_없는_거래는_건물_없이_넣는다() {
        long buildingId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, buildingId);
        saveRaw(DEAL_YEAR_MONTH, List.of(with(testItems().getFirst(), Map.of("bonbun", " "))));

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result).isEqualTo(new ApplyResult(1, 0));
        assertThat(countOf("sale_transaction where sigungu_code = '00000' and building_id is null")).isEqualTo(1);
    }

    @Test
    void 본번이_0000_인_거래는_같은_번호의_필지에_건물이_있어도_붙지_않는다() {
        String blockPnu = "0000010700300000000";
        long buildingId = insertBuilding(APARTMENT, blockPnu);
        insertParcel(blockPnu, APARTMENT, buildingId);
        saveRaw(DEAL_YEAR_MONTH, List.of(
                with(testItems().getFirst(), Map.of("landCd", "3", "bonbun", "0000", "bubun", "0000"))));

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result).isEqualTo(new ApplyResult(1, 0));
        assertThat(countOf("sale_transaction where building_id = " + buildingId)).isZero();
    }

    @Test
    void 같은_달을_다시_반영하면_지우고_다시_넣어서_건수가_늘지_않는다() {
        saveRaw(DEAL_YEAR_MONTH, testItems());
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result.tradeCount()).isEqualTo(2);
        assertThat(countOf("sale_transaction where sigungu_code = '00000'")).isEqualTo(2);
    }

    @Test
    void 건물이_새로_생긴_뒤에_다시_반영하면_그_건물에_붙는다() {
        saveRaw(DEAL_YEAR_MONTH, testItems());
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        long buildingId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, buildingId);

        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result).isEqualTo(new ApplyResult(2, 1));
        assertThat(countOf("sale_transaction where building_id = " + buildingId)).isEqualTo(1);
        assertThat(countOf("sale_transaction where sigungu_code = '00000'")).isEqualTo(2);
    }

    @Test
    void 원본이_0건이면_그_달의_거래를_모두_지운다() {
        saveRaw(DEAL_YEAR_MONTH, testItems());
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        saveRaw(DEAL_YEAR_MONTH, List.of());
        ApplyResult result = tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result).isEqualTo(new ApplyResult(0, 0));
        assertThat(countOf("sale_transaction where sigungu_code = '00000'")).isZero();
    }

    @Test
    void 다른_달의_거래는_건드리지_않는다() {
        // 9월 말일과 10월 첫날·말일의 거래. 달의 경계에서 옆 달 것을 지우지 않는지 본다
        TradeItem item = testItems().getFirst();
        saveRaw(PREVIOUS_YEAR_MONTH, List.of(with(item, Map.of("dealMonth", "9", "dealDay", "30"))));
        saveRaw(DEAL_YEAR_MONTH, List.of(with(item, Map.of("dealDay", "1")), with(item, Map.of("dealDay", "31"))));
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, PREVIOUS_YEAR_MONTH);
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        assertThat(countOf("sale_transaction where sigungu_code = '00000'")).isEqualTo(3);

        saveRaw(DEAL_YEAR_MONTH, List.of());
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(jdbcTemplate.queryForList(
                "select deal_date::text from sale_transaction where sigungu_code = '00000'", String.class))
                .containsExactly("2026-09-30");

        saveRaw(DEAL_YEAR_MONTH, List.of(with(item, Map.of("dealDay", "1"))));
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, PREVIOUS_YEAR_MONTH);

        assertThat(jdbcTemplate.queryForList(
                "select deal_date::text from sale_transaction where sigungu_code = '00000' order by deal_date",
                String.class))
                .containsExactly("2026-09-30", "2026-10-01");
    }

    @Test
    void 원본에_요청한_계약월이_아닌_거래가_있으면_예외를_던지고_아무것도_바꾸지_않는다() {
        saveRaw(DEAL_YEAR_MONTH, testItems());
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        saveRaw(DEAL_YEAR_MONTH, List.of(with(testItems().getFirst(), Map.of("dealMonth", "9"))));

        assertThatThrownBy(() -> tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("계약월");
        assertThat(countOf("sale_transaction where sigungu_code = '00000'")).isEqualTo(2);
    }

    @Test
    void 반영하면_트랜잭션이_끝날_때까지_묶음마다_잠금을_하나씩_잡고_있다() {
        long before = heldAdvisoryLocks();

        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        assertThat(heldAdvisoryLocks()).isEqualTo(before + 1);

        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, PREVIOUS_YEAR_MONTH);
        assertThat(heldAdvisoryLocks()).isEqualTo(before + 2);
    }

    @Test
    void 전월세는_매매와_같은_방법으로_건물과_평형에_붙어_전월세_테이블에_들어간다() {
        insertLegalDong("10700", "신사동");
        long buildingId = insertBuilding(APARTMENT, FIRST_PNU, "신사동");
        insertParcel(FIRST_PNU, APARTMENT, buildingId);
        insertAreaType(buildingId, "46.5");
        saveRentRaw(List.of(rentItem("591-11", "46.51", "50")));

        ApplyResult result = tradeApplyService.apply(RENT_SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result).isEqualTo(new ApplyResult(1, 1));
        Map<String, Object> row = jdbcTemplate.queryForMap("""
                select housing_type, legal_dong_name, jibun, complex_name, deal_date::text as deal_date, deposit, monthly_rent,
                       contract_start_month::text as contract_start_month, contract_end_month::text as contract_end_month,
                       contract_type, used_renewal_right, previous_deposit,
                       (select t.exclusive_area::text from building_area_type t where t.id = r.building_area_type_id) as area
                from rent_transaction r
                where building_id = ?
                """, buildingId);
        assertThat(row).containsEntry("housing_type", "APT")
                .containsEntry("legal_dong_name", "신사동")
                .containsEntry("jibun", "591-11")
                .containsEntry("complex_name", "테스트아파트")
                .containsEntry("deal_date", "2026-10-02")
                .containsEntry("deposit", 120_000)
                .containsEntry("monthly_rent", 50)
                .containsEntry("contract_start_month", "2026-11-01")
                .containsEntry("contract_end_month", "2028-11-01")
                .containsEntry("contract_type", "갱신")
                .containsEntry("used_renewal_right", true)
                .containsEntry("previous_deposit", 110_000)
                .containsEntry("area", "46.50");
        assertThat(countOf("sale_transaction where sigungu_code = '00000'")).isZero();
    }

    @Test
    void 전월세도_계약일_뒤에_헐린_건물에_붙는다() {
        // 전월세는 법정동 코드를 주지 않아 법정동(legal_dong)에서 이름으로 찾는다. 서 있는 건물이 없어도 찾는다.
        insertLegalDong("10700", "신사동");
        long closedId = insertClosedBuilding(APARTMENT, FIRST_PNU, "2027-03-01");
        saveRentRaw(List.of(rentItem("591-11", "46.51", "0")));

        ApplyResult result = tradeApplyService.apply(RENT_SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(result).isEqualTo(new ApplyResult(1, 1));
        assertThat(countOf("rent_transaction where closed_building_id = " + closedId
                + " and building_id is null and monthly_rent = 0")).isEqualTo(1);
    }

    @Test
    void 전월세를_반영해도_같은_시군구_같은_달의_매매는_그대로이고_다시_반영해도_건수가_늘지_않는다() {
        saveRaw(DEAL_YEAR_MONTH, testItems());
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        saveRentRaw(List.of(rentItem("591-11", "46.51", "50"), rentItem("1-1", "59.9", "0")));

        tradeApplyService.apply(RENT_SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        ApplyResult again = tradeApplyService.apply(RENT_SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(again).isEqualTo(new ApplyResult(2, 0));
        assertThat(countOf("rent_transaction where sigungu_code = '00000'")).isEqualTo(2);
        assertThat(countOf("sale_transaction where sigungu_code = '00000'")).isEqualTo(2);
    }

    @Test
    void 건물의_실거래_단지명은_매매와_전월세를_합쳐_가장_많이_나온_단지명이다() {
        insertLegalDong("10700", "신사동");
        long buildingId = insertBuilding(APARTMENT, FIRST_PNU, "신사동");
        insertParcel(FIRST_PNU, APARTMENT, buildingId);
        TradeItem sale = testItems().getFirst();
        saveRaw(PREVIOUS_YEAR_MONTH, List.of(with(sale, Map.of("dealMonth", "9", "aptNm", "매매단지"))));
        saveRaw(DEAL_YEAR_MONTH, List.of(with(sale, Map.of("aptNm", "매매단지"))));
        saveRentRaw(List.of(rentItem("591-11", "46.51", "0"), rentItem("591-11", "46.51", "50"), rentItem("591-11", "46.51", "60")));

        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, PREVIOUS_YEAR_MONTH);
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        assertThat(tradeNameOf(buildingId)).isEqualTo("매매단지");

        // 전월세 3건이 매매 2건보다 많다
        tradeApplyService.apply(RENT_SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        assertThat(tradeNameOf(buildingId)).isEqualTo("테스트아파트");
    }

    @Test
    void 단지명의_건수가_같으면_가나다순으로_앞선_이름이_실거래_단지명이다() {
        long buildingId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, buildingId);
        TradeItem sale = testItems().getFirst();
        saveRaw(DEAL_YEAR_MONTH, List.of(with(sale, Map.of("aptNm", "나단지")), with(sale, Map.of("aptNm", "가단지"))));

        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(tradeNameOf(buildingId)).isEqualTo("가단지");
    }

    @Test
    void 붙은_거래가_없어지면_실거래_단지명을_비우고_대장_이름은_그대로다() {
        long buildingId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, buildingId);
        jdbcTemplate.update("update building set name = '대장이름' where id = ?", buildingId);
        saveRaw(DEAL_YEAR_MONTH, testItems());
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        assertThat(tradeNameOf(buildingId)).isEqualTo("압구정화이트빌");

        saveRaw(DEAL_YEAR_MONTH, List.of());
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(tradeNameOf(buildingId)).isNull();
        assertThat(jdbcTemplate.queryForObject("select name from building where id = ?", String.class, buildingId))
                .isEqualTo("대장이름");
    }

    @Test
    void 단지명_자리에_지번이_적힌_거래는_실거래_단지명을_셀_때_뺀다() {
        long buildingId = insertBuilding(APARTMENT, FIRST_PNU);
        insertParcel(FIRST_PNU, APARTMENT, buildingId);
        TradeItem sale = testItems().getFirst();
        saveRaw(DEAL_YEAR_MONTH, List.of(with(sale, Map.of("aptNm", "(591-11)")), with(sale, Map.of("aptNm", "591-11"))));

        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        // 받은 단지명은 거래에 그대로 남고, 건물의 실거래 단지명만 빈다
        assertThat(countOf("sale_transaction where complex_name in ('(591-11)', '591-11') and building_id = " + buildingId))
                .isEqualTo(2);
        assertThat(tradeNameOf(buildingId)).isNull();

        saveRaw(DEAL_YEAR_MONTH, List.of(with(sale, Map.of("aptNm", "(591-11)")), with(sale, Map.of("aptNm", "591-11")),
                with(sale, Map.of("aptNm", "진짜이름(591-11)"))));
        tradeApplyService.apply(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        assertThat(tradeNameOf(buildingId)).isEqualTo("진짜이름(591-11)");
    }

    private String tradeNameOf(long buildingId) {
        return jdbcTemplate.queryForObject("select trade_name from building where id = ?", String.class, buildingId);
    }

    /** 전월세 항목(2026-10-02 계약, 신사동). 필드 이름은 실제 응답과 같다. */
    private TradeItem rentItem(String jibun, String exclusiveArea, String monthlyRent) {
        return jsonMapper.convertValue(Map.ofEntries(
                Map.entry("aptNm", "테스트아파트"), Map.entry("umdNm", "신사동"), Map.entry("jibun", jibun),
                Map.entry("dealYear", "2026"), Map.entry("dealMonth", "10"), Map.entry("dealDay", "2"),
                Map.entry("deposit", "120,000"), Map.entry("monthlyRent", monthlyRent),
                Map.entry("excluUseAr", exclusiveArea), Map.entry("floor", "7"), Map.entry("buildYear", "2003"),
                Map.entry("contractTerm", "26.11~28.11"), Map.entry("contractType", "갱신"),
                Map.entry("useRRRight", "사용"), Map.entry("preDeposit", "110,000"), Map.entry("preMonthlyRent", "40")),
                TradeItem.class);
    }

    private void saveRentRaw(List<TradeItem> items) {
        rawStore.replace(RENT_SOURCE.name(), TradeCollectService.requestKeyOf(SIGUNGU_CODE, DEAL_YEAR_MONTH),
                items.stream().map(jsonMapper::writeValueAsString).toList());
    }

    /** 그 건물에 붙은 거래의 평형 전용면적. 평형에 붙지 못했으면 null. */
    private String linkedAreaOf(long buildingId) {
        return jdbcTemplate.queryForObject("""
                select (select t.exclusive_area::text from building_area_type t where t.id = s.building_area_type_id)
                from sale_transaction s
                where s.building_id = ?
                """, String.class, buildingId);
    }

    private void insertAreaType(long buildingId, String exclusiveArea) {
        jdbcTemplate.update("""
                insert into building_area_type (building_id, exclusive_area, household_count) values (?, cast(? as numeric), 10)
                """, buildingId, exclusiveArea);
    }

    /** 이 테스트의 트랜잭션(연결)이 잡고 있는 권고 잠금(advisory lock) 수. 묶음 잠금이 이것이다. */
    private long heldAdvisoryLocks() {
        return countOf("pg_locks where locktype = 'advisory' and pid = pg_backend_pid()");
    }

    /** 건물 한 줄을 넣는다. 꼭 있어야 하는 칸만 채운다. */
    private long insertBuilding(String housingType, String pnu) {
        return insertBuilding(housingType, pnu, "테스트동");
    }

    /** 헐린 건물 한 줄을 넣는다. */
    private long insertClosedBuilding(String housingType, String pnu, String closedDate) {
        return jdbcTemplate.queryForObject("""
                insert into closed_building (housing_type, pnu, closed_date, household_count)
                values (?, ?, cast(? as date), 1)
                returning id
                """, Long.class, housingType, pnu, closedDate);
    }

    private void approve(long buildingId, String approvedDate) {
        jdbcTemplate.update("update building set approved_date = cast(? as date) where id = ?", approvedDate, buildingId);
    }

    private long insertBuilding(String housingType, String pnu, String legalDongName) {
        return jdbcTemplate.queryForObject("""
                insert into building (housing_type, pnu, sigungu_code, legal_dong_code, legal_dong_name)
                values (?, ?, ?, ?, ?)
                returning id
                """, Long.class, housingType, pnu, SIGUNGU_CODE, pnu.substring(5, 10), legalDongName);
    }

    /** 법정동 한 줄을 넣는다. 거래의 법정동 이름으로 코드를 찾는 데 쓰인다. */
    private void insertLegalDong(String legalDongCode, String name) {
        jdbcTemplate.update("insert into legal_dong (sigungu_code, legal_dong_code, sido_name, sigungu_name, eup_myeon_dong_name) values (?, ?, ?, ?, ?)",
                SIGUNGU_CODE, legalDongCode, "테스트도", "테스트구", name);
    }

    private void insertParcel(String pnu, String housingType, long buildingId) {
        jdbcTemplate.update("insert into building_parcel (pnu, housing_type, building_id) values (?, ?, ?)",
                pnu, housingType, buildingId);
    }

    private void saveRaw(String dealYearMonth, List<TradeItem> items) {
        rawStore.replace(SOURCE.name(), TradeCollectService.requestKeyOf(SIGUNGU_CODE, dealYearMonth),
                items.stream().map(jsonMapper::writeValueAsString).toList());
    }

    /** 실제 응답 두 건(2026년 10월)의 시군구 코드만 테스트용(00000)으로 바꾼다. 필지 번호가 00000 으로 시작하게 된다. */
    private List<TradeItem> testItems() {
        return itemsOf("apt-trade-two-items.xml");
    }

    /** 실제 오피스텔 응답 두 건(2026년 11월, 삼성동 144-1 과 역삼동 702-10). */
    private List<TradeItem> officetelItems() {
        return itemsOf("offi-trade-two-items.xml");
    }

    private List<TradeItem> itemsOf(String name) {
        try (InputStream in = getClass().getResourceAsStream("/molit/" + name)) {
            return new TradeResponseParser().parsePage(in.readAllBytes()).items().stream()
                    .map(item -> with(item, Map.of("sggCd", SIGUNGU_CODE)))
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 항목의 일부 필드만 바꾼 복사본. */
    @SuppressWarnings("unchecked")
    private TradeItem with(TradeItem item, Map<String, String> changes) {
        Map<String, Object> fields = jsonMapper.convertValue(item, Map.class);
        fields.putAll(changes);
        return jsonMapper.convertValue(fields, TradeItem.class);
    }

    private long countOf(String tableAndCondition) {
        return jdbcTemplate.queryForObject("select count(*) from " + tableAndCondition, Long.class);
    }
}

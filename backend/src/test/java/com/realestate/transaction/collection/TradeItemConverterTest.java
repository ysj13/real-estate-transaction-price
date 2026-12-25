package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.realestate.transaction.collection.TradeItemConverter.RentRow;
import com.realestate.transaction.collection.TradeItemConverter.SaleRow;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** 저장해 둔 실제 응답의 항목을 서비스 테이블 값으로 바꾸는지 확인한다. DB 와 API 를 쓰지 않는다. */
class TradeItemConverterTest {

    private static final String REQUESTED_SIGUNGU_CODE = "11680";
    /** 법정동 이름으로는 코드를 찾지 못하는 경우 */
    private static final TradeItemConverter.LegalDongCodeFinder NO_LEGAL_DONG_CODES = (sigunguCode, name) -> null;
    /** 강남구(11680)의 삼성동만 아는 경우 */
    private static final TradeItemConverter.LegalDongCodeFinder GANGNAM_CODES =
            (sigunguCode, name) -> sigunguCode.equals("11680") && name.equals("삼성동") ? "10500" : null;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void 거래_항목을_숫자와_날짜로_바꾼다() {
        SaleRow sale = TradeItemConverter.toSaleRow(firstItem(), REQUESTED_SIGUNGU_CODE, NO_LEGAL_DONG_CODES);

        assertThat(sale.dealDate()).isEqualTo(LocalDate.of(2026, 10, 2));
        assertThat(sale.dealAmount()).isEqualTo(60_000);
        assertThat(sale.exclusiveArea()).isEqualByComparingTo(new BigDecimal("46.51"));
        assertThat(sale.floor()).isEqualTo(7);
        assertThat(sale.buildYear()).isEqualTo(2003);
        assertThat(sale.dealType()).isEqualTo("중개거래");
    }

    @Test
    void 법정동_이름과_지번과_단지명은_받은_그대로_둔다() {
        SaleRow sale = TradeItemConverter.toSaleRow(firstItem(), REQUESTED_SIGUNGU_CODE, NO_LEGAL_DONG_CODES);

        assertThat(sale.legalDongName()).isEqualTo("신사동");
        assertThat(sale.jibun()).isEqualTo("591-11");
        assertThat(sale.complexName()).isEqualTo("압구정화이트빌");
    }

    @Test
    void 공백_한_칸으로_온_값은_null_로_본다() {
        TradeItem item = with(firstItem(), Map.of("aptNm", " ", "jibun", " ", "buildYear", " "));

        SaleRow sale = TradeItemConverter.toSaleRow(item, REQUESTED_SIGUNGU_CODE, NO_LEGAL_DONG_CODES);

        assertThat(sale.dong()).isNull();
        assertThat(sale.canceled()).isFalse();
        assertThat(sale.canceledDate()).isNull();
        assertThat(sale.registeredDate()).isNull();
        assertThat(sale.complexName()).isNull();
        assertThat(sale.jibun()).isNull();
        assertThat(sale.buildYear()).isNull();
    }

    @Test
    void 해제된_거래와_등기일자를_읽는다() {
        TradeItem item = with(firstItem(), Map.of("cdealType", "O", "cdealDay", "26.11.05", "rgstDate", "26.12.01"));

        SaleRow sale = TradeItemConverter.toSaleRow(item, REQUESTED_SIGUNGU_CODE, NO_LEGAL_DONG_CODES);

        assertThat(sale.canceled()).isTrue();
        assertThat(sale.canceledDate()).isEqualTo(LocalDate.of(2026, 11, 5));
        assertThat(sale.registeredDate()).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    void 시군구와_법정동과_필지_구분과_본번_부번으로_필지_번호를_만든다() {
        SaleRow sale = TradeItemConverter.toSaleRow(firstItem(), REQUESTED_SIGUNGU_CODE, NO_LEGAL_DONG_CODES);

        assertThat(sale.pnu()).isEqualTo("1168010700105910011");
    }

    @Test
    void 필지_번호의_시군구는_항목의_것을_쓰고_없으면_요청한_코드를_쓴다() {
        SaleRow fromItem = TradeItemConverter.toSaleRow(firstItem(), "99999", NO_LEGAL_DONG_CODES);
        SaleRow fromRequest = TradeItemConverter.toSaleRow(with(firstItem(), Map.of("sggCd", " ")), "99999", NO_LEGAL_DONG_CODES);

        assertThat(fromItem.pnu()).isEqualTo("1168010700105910011");
        assertThat(fromRequest.pnu()).isEqualTo("9999910700105910011");
    }

    @Test
    void 산_필지는_필지_구분을_받은_그대로_넣는다() {
        assertThat(pnuWith(Map.of("landCd", "2"))).isEqualTo("1168010700205910011");
    }

    @Test
    void 필지_구분이_대지나_산이_아니면_필지를_가리키지_못하므로_필지_번호를_비운다() {
        assertThat(pnuWith(Map.of("landCd", "3"))).isNull();
        assertThat(pnuWith(Map.of("landCd", "9"))).isNull();
    }

    @Test
    void 본번이_0000_이면_필지를_가리키지_못하므로_필지_번호를_비운다() {
        assertThat(pnuWith(Map.of("bonbun", "0000", "bubun", "0000"))).isNull();
        assertThat(pnuWith(Map.of("bonbun", "0000"))).isNull();
        assertThat(pnuWith(Map.of("bonbun", "0"))).isNull();
    }

    @Test
    void 부번은_0000_이어도_필지_번호를_만든다() {
        assertThat(pnuWith(Map.of("bubun", "0000"))).isEqualTo("1168010700105910000");
    }

    @Test
    void 필지_번호의_재료가_없거나_숫자가_아니면_필지_번호를_비운다() {
        assertThat(pnuWith(Map.of("umdCd", " "))).isNull();
        assertThat(pnuWith(Map.of("landCd", " "))).isNull();
        assertThat(pnuWith(Map.of("bonbun", " "))).isNull();
        assertThat(pnuWith(Map.of("bubun", " "))).isNull();
        assertThat(pnuWith(Map.of("bonbun", "59A1"))).isNull();
    }

    @Test
    void 다_붙인_것이_19자리가_아니면_필지_번호를_비운다() {
        assertThat(pnuWith(Map.of("umdCd", "107"))).isNull();
        assertThat(pnuWith(Map.of("bonbun", "12345"))).isNull();
    }

    @Test
    void 단지_코드가_없어도_거래를_만든다() {
        TradeItem item = with(firstItem(), Map.of("aptSeq", " "));

        SaleRow sale = TradeItemConverter.toSaleRow(item, REQUESTED_SIGUNGU_CODE, NO_LEGAL_DONG_CODES);

        assertThat(sale.pnu()).isEqualTo("1168010700105910011");
        assertThat(sale.dealAmount()).isEqualTo(60_000);
    }

    @Test
    void 법정동_이름이_없으면_예외를_던진다() {
        TradeItem item = with(firstItem(), Map.of("umdNm", " "));

        assertThatThrownBy(() -> TradeItemConverter.toSaleRow(item, REQUESTED_SIGUNGU_CODE, NO_LEGAL_DONG_CODES))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("umdNm");
    }

    @Test
    void 거래금액이_없으면_예외를_던진다() {
        TradeItem item = with(firstItem(), Map.of("dealAmount", " "));

        assertThatThrownBy(() -> TradeItemConverter.toSaleRow(item, REQUESTED_SIGUNGU_CODE, NO_LEGAL_DONG_CODES))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dealAmount");
    }

    @Test
    void 법정동_코드와_본번_부번을_주지_않는_항목은_법정동_이름과_지번으로_필지_번호를_만든다() {
        SaleRow sale = TradeItemConverter.toSaleRow(firstOfficetelItem(), REQUESTED_SIGUNGU_CODE, GANGNAM_CODES);

        assertThat(sale.pnu()).isEqualTo("1168010500101440001"); // 삼성동 144-1
        assertThat(sale.legalDongName()).isEqualTo("삼성동");
        assertThat(sale.jibun()).isEqualTo("144-1");
    }

    @Test
    void 지번이_본번뿐이면_부번은_0000_이고_산이_붙으면_필지_구분이_산이다() {
        assertThat(officetelPnuWith(Map.of("jibun", "144"))).isEqualTo("1168010500101440000");
        assertThat(officetelPnuWith(Map.of("jibun", "산36-10"))).isEqualTo("1168010500200360010");
        assertThat(officetelPnuWith(Map.of("jibun", "산 36"))).isEqualTo("1168010500200360000");
    }

    @Test
    void 지번이_필지를_가리키지_않으면_필지_번호를_비운다() {
        assertThat(officetelPnuWith(Map.of("jibun", " "))).isNull();
        assertThat(officetelPnuWith(Map.of("jibun", "가-"))).isNull();
        assertThat(officetelPnuWith(Map.of("jibun", "1**"))).isNull();
        assertThat(officetelPnuWith(Map.of("jibun", "0"))).isNull();
        assertThat(officetelPnuWith(Map.of("jibun", "12345"))).isNull();
    }

    @Test
    void 법정동_이름으로_코드를_찾지_못하면_필지_번호를_비운다() {
        assertThat(officetelPnuWith(Map.of("umdNm", "없는동"))).isNull();
    }

    @Test
    void 법정동_코드는_항목의_시군구에서_찾는다() {
        TradeItem item = with(firstOfficetelItem(), Map.of("sggCd", "11650"));

        assertThat(TradeItemConverter.toSaleRow(item, REQUESTED_SIGUNGU_CODE, GANGNAM_CODES).pnu()).isNull();
    }

    @Test
    void 단지명은_API_마다_다른_필드에서_읽는다() {
        SaleRow sale = TradeItemConverter.toSaleRow(firstOfficetelItem(), REQUESTED_SIGUNGU_CODE, GANGNAM_CODES);

        assertThat(sale.complexName()).isEqualTo("삼성동 현대위버포레 오피스텔");
        assertThat(sale.dong()).isNull();
        assertThat(sale.dealAmount()).isEqualTo(32_000);
        assertThat(sale.exclusiveArea()).isEqualByComparingTo(new BigDecimal("20.94"));
    }

    @Test
    void 연립_다세대는_단지명을_mhouseNm_에서_읽고_필지_번호를_동_이름과_지번으로_만든다() {
        SaleRow sale = TradeItemConverter.toSaleRow(
                firstItemOf("row-house-trade-two-items.xml"), REQUESTED_SIGUNGU_CODE,
                (sigunguCode, name) -> name.equals("역삼동") ? "10100" : null);

        assertThat(sale.complexName()).isEqualTo("꿈꾸지오(697-23)");
        assertThat(sale.pnu()).isEqualTo("1168010100106970023");
        assertThat(sale.dealAmount()).isEqualTo(32_000);
    }

    @Test
    void 전월세_항목을_보증금과_월세와_계약_기간으로_바꾼다() {
        RentRow rent = TradeItemConverter.toRentRow(rentItem(Map.of()), REQUESTED_SIGUNGU_CODE, GANGNAM_CODES);

        assertThat(rent.pnu()).isEqualTo("1168010500101440001");
        assertThat(rent.complexName()).isEqualTo("테스트아파트");
        assertThat(rent.dealDate()).isEqualTo(LocalDate.of(2026, 10, 2));
        assertThat(rent.deposit()).isEqualTo(120_000);
        assertThat(rent.monthlyRent()).isEqualTo(50);
        assertThat(rent.exclusiveArea()).isEqualByComparingTo(new BigDecimal("84.97"));
        assertThat(rent.contractStartMonth()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(rent.contractEndMonth()).isEqualTo(LocalDate.of(2028, 11, 1));
        assertThat(rent.contractType()).isEqualTo("갱신");
        assertThat(rent.usedRenewalRight()).isTrue();
        assertThat(rent.previousDeposit()).isEqualTo(110_000);
        assertThat(rent.previousMonthlyRent()).isEqualTo(40);
    }

    @Test
    void 전월세_항목의_계약_기간과_종전_금액이_비어_있으면_비워_둔다() {
        RentRow rent = TradeItemConverter.toRentRow(rentItem(Map.of("contractTerm", " ", "contractType", " ",
                "useRRRight", " ", "preDeposit", " ", "preMonthlyRent", " ", "monthlyRent", "0")),
                REQUESTED_SIGUNGU_CODE, GANGNAM_CODES);

        assertThat(rent.monthlyRent()).isZero();
        assertThat(rent.contractStartMonth()).isNull();
        assertThat(rent.contractEndMonth()).isNull();
        assertThat(rent.contractType()).isNull();
        assertThat(rent.usedRenewalRight()).isFalse();
        assertThat(rent.previousDeposit()).isNull();
        assertThat(rent.previousMonthlyRent()).isNull();
    }

    @Test
    void 전월세_항목의_계약_기간에_끝_월만_있으면_시작_월은_비워_둔다() {
        RentRow rent = TradeItemConverter.toRentRow(rentItem(Map.of("contractTerm", "~27.04")),
                REQUESTED_SIGUNGU_CODE, GANGNAM_CODES);

        assertThat(rent.contractStartMonth()).isNull();
        assertThat(rent.contractEndMonth()).isEqualTo(LocalDate.of(2027, 4, 1));
    }

    @Test
    void 전월세_항목의_계약_기간이_다른_형식이면_예외를_던진다() {
        assertThatThrownBy(() -> TradeItemConverter.toRentRow(rentItem(Map.of("contractTerm", "2026년 11월")),
                REQUESTED_SIGUNGU_CODE, GANGNAM_CODES))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("계약 기간");
    }

    @Test
    void 전월세_항목에_보증금이_없으면_예외를_던진다() {
        assertThatThrownBy(() -> TradeItemConverter.toRentRow(rentItem(Map.of("deposit", " ")),
                REQUESTED_SIGUNGU_CODE, GANGNAM_CODES))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("deposit");
    }

    @Test
    void 실제_아파트_전월세_응답의_항목을_바꾼다() {
        RentRow rent = TradeItemConverter.toRentRow(firstItemOf("apt-rent-two-items.xml"), REQUESTED_SIGUNGU_CODE,
                (sigunguCode, name) -> name.equals("율현동") ? "11300" : null);

        assertThat(rent.pnu()).isEqualTo("1168011300103650000");
        assertThat(rent.complexName()).isEqualTo("강남한신휴플러스6단지");
        assertThat(rent.dealDate()).isEqualTo(LocalDate.of(2026, 10, 3));
        assertThat(rent.deposit()).isEqualTo(73_500);
        assertThat(rent.monthlyRent()).isZero();
        assertThat(rent.contractStartMonth()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(rent.contractEndMonth()).isEqualTo(LocalDate.of(2028, 10, 1));
        assertThat(rent.contractType()).isEqualTo("갱신");
        assertThat(rent.usedRenewalRight()).isTrue();
        assertThat(rent.previousDeposit()).isEqualTo(70_000);
        assertThat(rent.previousMonthlyRent()).isNull();
    }

    /** 전월세 항목. 필드 이름은 실제 응답과 같다 (삼성동 144-1). */
    private TradeItem rentItem(Map<String, String> changes) {
        Map<String, String> fields = new java.util.HashMap<>(Map.ofEntries(
                Map.entry("aptNm", "테스트아파트"), Map.entry("umdNm", "삼성동"), Map.entry("jibun", "144-1"),
                Map.entry("dealYear", "2026"), Map.entry("dealMonth", "10"), Map.entry("dealDay", "2"),
                Map.entry("deposit", "120,000"), Map.entry("monthlyRent", "50"), Map.entry("excluUseAr", "84.97"),
                Map.entry("floor", "7"), Map.entry("buildYear", "2003"), Map.entry("contractTerm", "26.11~28.11"),
                Map.entry("contractType", "갱신"), Map.entry("useRRRight", "사용"),
                Map.entry("preDeposit", "110,000"), Map.entry("preMonthlyRent", "40")));
        fields.putAll(changes);
        return jsonMapper.convertValue(fields, TradeItem.class);
    }

    private String officetelPnuWith(Map<String, String> changes) {
        return TradeItemConverter.toSaleRow(with(firstOfficetelItem(), changes), REQUESTED_SIGUNGU_CODE, GANGNAM_CODES).pnu();
    }

    private TradeItem firstOfficetelItem() {
        return firstItemOf("offi-trade-two-items.xml");
    }

    private String pnuWith(Map<String, String> changes) {
        return TradeItemConverter.toSaleRow(with(firstItem(), changes), REQUESTED_SIGUNGU_CODE, NO_LEGAL_DONG_CODES).pnu();
    }

    private TradeItem firstItem() {
        return firstItemOf("apt-trade-two-items.xml");
    }

    private TradeItem firstItemOf(String name) {
        try (InputStream in = getClass().getResourceAsStream("/molit/" + name)) {
            List<TradeItem> items = new TradeResponseParser().parsePage(in.readAllBytes()).items();
            return items.get(0);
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
}

package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void 거래_항목을_숫자와_날짜로_바꾼다() {
        SaleRow sale = TradeItemConverter.toSaleRow(firstItem(), REQUESTED_SIGUNGU_CODE);

        assertThat(sale.dealDate()).isEqualTo(LocalDate.of(2026, 10, 2));
        assertThat(sale.dealAmount()).isEqualTo(60_000);
        assertThat(sale.exclusiveArea()).isEqualByComparingTo(new BigDecimal("46.51"));
        assertThat(sale.floor()).isEqualTo(7);
        assertThat(sale.buildYear()).isEqualTo(2003);
        assertThat(sale.dealType()).isEqualTo("중개거래");
    }

    @Test
    void 법정동_이름과_지번과_단지명은_받은_그대로_둔다() {
        SaleRow sale = TradeItemConverter.toSaleRow(firstItem(), REQUESTED_SIGUNGU_CODE);

        assertThat(sale.legalDongName()).isEqualTo("신사동");
        assertThat(sale.jibun()).isEqualTo("591-11");
        assertThat(sale.complexName()).isEqualTo("압구정화이트빌");
    }

    @Test
    void 공백_한_칸으로_온_값은_null_로_본다() {
        AptTradeItem item = with(firstItem(), Map.of("aptNm", " ", "jibun", " ", "buildYear", " "));

        SaleRow sale = TradeItemConverter.toSaleRow(item, REQUESTED_SIGUNGU_CODE);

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
        AptTradeItem item = with(firstItem(), Map.of("cdealType", "O", "cdealDay", "26.11.05", "rgstDate", "26.12.01"));

        SaleRow sale = TradeItemConverter.toSaleRow(item, REQUESTED_SIGUNGU_CODE);

        assertThat(sale.canceled()).isTrue();
        assertThat(sale.canceledDate()).isEqualTo(LocalDate.of(2026, 11, 5));
        assertThat(sale.registeredDate()).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    void 시군구와_법정동과_필지_구분과_본번_부번으로_필지_번호를_만든다() {
        SaleRow sale = TradeItemConverter.toSaleRow(firstItem(), REQUESTED_SIGUNGU_CODE);

        assertThat(sale.pnu()).isEqualTo("1168010700105910011");
    }

    @Test
    void 필지_번호의_시군구는_항목의_것을_쓰고_없으면_요청한_코드를_쓴다() {
        SaleRow fromItem = TradeItemConverter.toSaleRow(firstItem(), "99999");
        SaleRow fromRequest = TradeItemConverter.toSaleRow(with(firstItem(), Map.of("sggCd", " ")), "99999");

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
        AptTradeItem item = with(firstItem(), Map.of("aptSeq", " "));

        SaleRow sale = TradeItemConverter.toSaleRow(item, REQUESTED_SIGUNGU_CODE);

        assertThat(sale.pnu()).isEqualTo("1168010700105910011");
        assertThat(sale.dealAmount()).isEqualTo(60_000);
    }

    @Test
    void 법정동_이름이_없으면_예외를_던진다() {
        AptTradeItem item = with(firstItem(), Map.of("umdNm", " "));

        assertThatThrownBy(() -> TradeItemConverter.toSaleRow(item, REQUESTED_SIGUNGU_CODE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("umdNm");
    }

    @Test
    void 거래금액이_없으면_예외를_던진다() {
        AptTradeItem item = with(firstItem(), Map.of("dealAmount", " "));

        assertThatThrownBy(() -> TradeItemConverter.toSaleRow(item, REQUESTED_SIGUNGU_CODE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dealAmount");
    }

    private String pnuWith(Map<String, String> changes) {
        return TradeItemConverter.toSaleRow(with(firstItem(), changes), REQUESTED_SIGUNGU_CODE).pnu();
    }

    private AptTradeItem firstItem() {
        try (InputStream in = getClass().getResourceAsStream("/molit/apt-trade-two-items.xml")) {
            List<AptTradeItem> items = new AptTradeResponseParser().parsePage(in.readAllBytes()).items();
            return items.get(0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 항목의 일부 필드만 바꾼 복사본. */
    @SuppressWarnings("unchecked")
    private AptTradeItem with(AptTradeItem item, Map<String, String> changes) {
        Map<String, Object> fields = jsonMapper.convertValue(item, Map.class);
        fields.putAll(changes);
        return jsonMapper.convertValue(fields, AptTradeItem.class);
    }
}

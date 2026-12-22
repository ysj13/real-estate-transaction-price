package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.realestate.transaction.collection.TradeItemConverter.BuildingSeed;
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

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void 거래_항목을_숫자와_날짜로_바꾼다() {
        SaleRow sale = TradeItemConverter.toSaleRow(firstItem());

        assertThat(sale.sourceSeq()).isEqualTo("11680-456");
        assertThat(sale.dealDate()).isEqualTo(LocalDate.of(2026, 10, 2));
        assertThat(sale.dealAmount()).isEqualTo(60_000);
        assertThat(sale.exclusiveArea()).isEqualByComparingTo(new BigDecimal("46.51"));
        assertThat(sale.floor()).isEqualTo(7);
        assertThat(sale.dealType()).isEqualTo("중개거래");
        assertThat(sale.agentSigunguName()).isEqualTo("서울 강남구");
    }

    @Test
    void 공백_한_칸으로_온_값은_null_로_본다() {
        SaleRow sale = TradeItemConverter.toSaleRow(firstItem());

        assertThat(sale.dong()).isNull();
        assertThat(sale.canceled()).isFalse();
        assertThat(sale.canceledDate()).isNull();
        assertThat(sale.registeredDate()).isNull();
    }

    @Test
    void 해제된_거래와_등기일자를_읽는다() {
        AptTradeItem item = with(firstItem(), Map.of("cdealType", "O", "cdealDay", "26.11.05", "rgstDate", "26.12.01"));

        SaleRow sale = TradeItemConverter.toSaleRow(item);

        assertThat(sale.canceled()).isTrue();
        assertThat(sale.canceledDate()).isEqualTo(LocalDate.of(2026, 11, 5));
        assertThat(sale.registeredDate()).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    void 건물_재료에_도로명_키와_필지_번호를_만든다() {
        BuildingSeed seed = TradeItemConverter.toBuildingSeed(firstItem(), "11680");

        assertThat(seed.sourceSeq()).isEqualTo("11680-456");
        assertThat(seed.sourceName()).isEqualTo("압구정화이트빌");
        assertThat(seed.buildYear()).isEqualTo(2003);
        assertThat(seed.sigunguCode()).isEqualTo("11680");
        assertThat(seed.legalDongCode()).isEqualTo("10700");
        assertThat(seed.legalDongName()).isEqualTo("신사동");
        assertThat(seed.jibun()).isEqualTo("591-11");
        assertThat(seed.roadAddress()).isEqualTo("논현로154길 11");
        assertThat(seed.roadKey()).isEqualTo("116804166147-0-11-0");
        assertThat(seed.roadName()).isEqualTo("논현로154길");
        assertThat(seed.pnu()).isEqualTo("1168010700105910011");
        assertThat(seed.landLeasehold()).isFalse();
    }

    @Test
    void 건물_부번이_있으면_도로명_주소에_붙인다() {
        AptTradeItem item = with(firstItem(), Map.of("roadNmBubun", "00008"));

        BuildingSeed seed = TradeItemConverter.toBuildingSeed(item, "11680");

        assertThat(seed.roadAddress()).isEqualTo("논현로154길 11-8");
        assertThat(seed.roadKey()).isEqualTo("116804166147-0-11-8");
    }

    @Test
    void 도로명이_없으면_도로명_주소와_키를_비운다() {
        AptTradeItem item = with(firstItem(), Map.of("roadNm", " ", "roadNmCd", " ", "roadNmBonbun", " "));

        BuildingSeed seed = TradeItemConverter.toBuildingSeed(item, "11680");

        assertThat(seed.roadAddress()).isNull();
        assertThat(seed.roadKey()).isNull();
        assertThat(seed.pnu()).isNotNull();
    }

    @Test
    void 단지_코드가_없으면_예외를_던진다() {
        AptTradeItem item = with(firstItem(), Map.of("aptSeq", " "));

        assertThatThrownBy(() -> TradeItemConverter.toSaleRow(item))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("aptSeq");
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

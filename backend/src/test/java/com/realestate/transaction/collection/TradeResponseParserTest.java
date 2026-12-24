package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 저장해 둔 실제 응답(src/test/resources/molit)으로 파싱을 확인한다. API 를 부르지 않는다. */
class TradeResponseParserTest {

    private final TradeResponseParser parser = new TradeResponseParser();

    @Test
    void 항목을_받은_문자열_그대로_읽는다() {
        List<TradeItem> items = parser.parsePage(load("apt-trade-two-items.xml")).items();

        assertThat(items).hasSize(2);
        TradeItem first = items.getFirst();
        assertThat(first.aptNm()).isEqualTo("압구정화이트빌");
        assertThat(first.aptSeq()).isEqualTo("11680-456");
        assertThat(first.sggCd()).isEqualTo("11680");
        assertThat(first.dealAmount()).isEqualTo("60,000"); // 쉼표를 지우지 않는다
        assertThat(first.aptDong()).isEqualTo(" ");          // 빈 값은 공백 한 칸 그대로
    }

    @Test
    void 오피스텔_응답은_단지명을_offiNm_으로_주고_법정동_코드와_본번_부번은_주지_않는다() {
        TradeItem first = parser.parsePage(load("offi-trade-two-items.xml")).items().getFirst();

        assertThat(first.offiNm()).isEqualTo("삼성동 현대위버포레 오피스텔");
        assertThat(first.sggNm()).isEqualTo("강남구");
        assertThat(first.jibun()).isEqualTo("144-1");
        assertThat(first.aptNm()).isNull();
        assertThat(first.umdCd()).isNull();
        assertThat(first.bonbun()).isNull();
        assertThat(first.unknownFields()).isNullOrEmpty();
    }

    @Test
    void 연립_다세대_응답은_단지명을_mhouseNm_으로_주고_법정동_코드와_본번_부번은_주지_않는다() {
        TradeItem first = parser.parsePage(load("row-house-trade-two-items.xml")).items().getFirst();

        assertThat(first.mhouseNm()).isEqualTo("꿈꾸지오(697-23)");
        assertThat(first.houseType()).isEqualTo("다세대");
        assertThat(first.landAr()).isEqualTo("13.35");
        assertThat(first.jibun()).isEqualTo("697-23");
        assertThat(first.umdCd()).isNull();
        assertThat(first.bonbun()).isNull();
        assertThat(first.unknownFields()).isNullOrEmpty();
    }

    @Test
    void 항목이_하나여도_목록으로_읽는다() {
        assertThat(parser.parsePage(load("apt-trade-one-item.xml")).items()).hasSize(1);
    }

    @Test
    void 명세에_없던_필드는_따로_담아_둔다() {
        TradeItem item = parser.parsePage(load("apt-trade-new-field.xml")).items().getFirst();

        assertThat(item.umdNm()).isNotBlank();
        assertThat(item.unknownFields()).containsEntry("newField", "새 값");
    }

    @Test
    void 거래가_없으면_빈_목록이다() {
        assertThat(parser.parsePage(load("apt-trade-empty.xml")).items()).isEmpty();
    }

    @Test
    void 한_쪽만_온_응답은_전체_건수를_따로_알려_준다() {
        TradeResponseParser.Page page = parser.parsePage(load("apt-trade-partial.xml"));

        assertThat(page.items()).hasSize(2);
        assertThat(page.totalCount()).isEqualTo(180);
    }

    @Test
    void 관문_오류는_결과_코드와_함께_예외로_바꾼다() {
        assertThatThrownBy(() -> parser.parsePage(load("gateway-key-not-registered.xml")))
                .isInstanceOfSatisfying(MolitApiException.class,
                        e -> assertThat(e.getResultCode()).isEqualTo("30"))
                .isNotInstanceOf(MolitDailyLimitExceededException.class);
    }

    @Test
    void 하루_호출_한도_초과는_따로_구분한다() {
        assertThatThrownBy(() -> parser.parsePage(load("gateway-daily-limit.xml")))
                .isInstanceOf(MolitDailyLimitExceededException.class);
    }

    @Test
    void XML_이_아니면_예외를_던진다() {
        assertThatThrownBy(() -> parser.parsePage("<html>점검 중</html".getBytes()))
                .isInstanceOf(MolitApiException.class);
    }

    private byte[] load(String name) {
        try (InputStream in = getClass().getResourceAsStream("/molit/" + name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

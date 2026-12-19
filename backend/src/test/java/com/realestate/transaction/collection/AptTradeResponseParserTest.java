package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 저장해 둔 실제 응답(src/test/resources/molit)으로 파싱을 확인한다. API 를 부르지 않는다. */
class AptTradeResponseParserTest {

    private final AptTradeResponseParser parser = new AptTradeResponseParser();

    @Test
    void 항목을_받은_문자열_그대로_읽는다() {
        List<AptTradeItem> items = parser.parse(load("apt-trade-two-items.xml"));

        assertThat(items).hasSize(2);
        AptTradeItem first = items.getFirst();
        assertThat(first.aptNm()).isEqualTo("압구정화이트빌");
        assertThat(first.aptSeq()).isEqualTo("11680-456");
        assertThat(first.sggCd()).isEqualTo("11680");
        assertThat(first.dealAmount()).isEqualTo("60,000"); // 쉼표를 지우지 않는다
        assertThat(first.aptDong()).isEqualTo(" ");          // 빈 값은 공백 한 칸 그대로
    }

    @Test
    void 항목이_하나여도_목록으로_읽는다() {
        assertThat(parser.parse(load("apt-trade-one-item.xml"))).hasSize(1);
    }

    @Test
    void 명세에_없던_필드는_따로_담아_둔다() {
        AptTradeItem item = parser.parse(load("apt-trade-new-field.xml")).getFirst();

        assertThat(item.umdNm()).isNotBlank();
        assertThat(item.unknownFields()).containsEntry("newField", "새 값");
    }

    @Test
    void 거래가_없으면_빈_목록이다() {
        assertThat(parser.parse(load("apt-trade-empty.xml"))).isEmpty();
    }

    @Test
    void 한_번에_다_받지_못하면_예외를_던진다() {
        assertThatThrownBy(() -> parser.parse(load("apt-trade-partial.xml")))
                .isInstanceOf(MolitApiException.class)
                .hasMessageContaining("180건 중 2건");
    }

    @Test
    void 관문_오류는_결과_코드와_함께_예외로_바꾼다() {
        assertThatThrownBy(() -> parser.parse(load("gateway-key-not-registered.xml")))
                .isInstanceOfSatisfying(MolitApiException.class,
                        e -> assertThat(e.getResultCode()).isEqualTo("30"))
                .isNotInstanceOf(MolitDailyLimitExceededException.class);
    }

    @Test
    void 하루_호출_한도_초과는_따로_구분한다() {
        assertThatThrownBy(() -> parser.parse(load("gateway-daily-limit.xml")))
                .isInstanceOf(MolitDailyLimitExceededException.class);
    }

    @Test
    void XML_이_아니면_예외를_던진다() {
        assertThatThrownBy(() -> parser.parse("<html>점검 중</html".getBytes()))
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

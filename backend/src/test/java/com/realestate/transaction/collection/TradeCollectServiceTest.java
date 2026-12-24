package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** API 호출만 가짜로 바꾸고 원본 저장은 개발 DB 에 실제로 한다. 테스트가 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class TradeCollectServiceTest {

    // 실제로는 없는 시군구 코드를 써서 진짜 원본과 섞이지 않게 한다.
    private static final String SIGUNGU_CODE = "00000";
    private static final String DEAL_YEAR_MONTH = "202610";
    private static final String REQUEST_KEY = "00000-202610";
    private static final TradeSource SOURCE = TradeSource.MOLIT_APARTMENT_TRADE;

    @Autowired
    private TradeCollectService tradeCollectService;

    @Autowired
    private RawStore rawStore;

    @MockitoBean
    private MolitTradeClient molitTradeClient;

    @Test
    void 받은_항목을_필드_이름과_값_그대로_원본에_넣는다() {
        given(molitTradeClient.fetch(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH)).willReturn(items("apt-trade-two-items.xml"));

        int count = tradeCollectService.collect(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(count).isEqualTo(2);
        List<String> payloads = rawStore.findPayloads(SOURCE.name(), REQUEST_KEY);
        assertThat(payloads).hasSize(2);
        assertThat(payloads.getFirst())
                .contains("\"aptSeq\": \"11680-456\"")
                .contains("\"dealAmount\": \"60,000\"") // 쉼표 그대로
                .contains("\"aptDong\": \" \"")          // 빈 값은 공백 한 칸 그대로
                .doesNotContain("unknownFields");
    }

    @Test
    void 명세에_없던_필드도_원본에_남는다() {
        given(molitTradeClient.fetch(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH)).willReturn(items("apt-trade-new-field.xml"));

        tradeCollectService.collect(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(rawStore.findPayloads(SOURCE.name(), REQUEST_KEY))
                .singleElement().asString().contains("\"newField\": \"새 값\"");
    }

    @Test
    void 같은_달을_두_번_수집해도_행_수가_같다() {
        given(molitTradeClient.fetch(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH)).willReturn(items("apt-trade-two-items.xml"));

        tradeCollectService.collect(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        tradeCollectService.collect(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(rawStore.findPayloads(SOURCE.name(), REQUEST_KEY)).hasSize(2);
    }

    @Test
    void 호출이_실패하면_기존_원본은_그대로_남는다() {
        given(molitTradeClient.fetch(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH)).willReturn(items("apt-trade-two-items.xml"));
        tradeCollectService.collect(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH);
        given(molitTradeClient.fetch(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH))
                .willThrow(new MolitDailyLimitExceededException("서비스 요청제한횟수 초과에러"));

        assertThatThrownBy(() -> tradeCollectService.collect(SOURCE, SIGUNGU_CODE, DEAL_YEAR_MONTH))
                .isInstanceOf(MolitDailyLimitExceededException.class);
        assertThat(rawStore.findPayloads(SOURCE.name(), REQUEST_KEY)).hasSize(2);
    }

    private List<TradeItem> items(String name) {
        try (InputStream in = getClass().getResourceAsStream("/molit/" + name)) {
            return new TradeResponseParser().parsePage(in.readAllBytes()).items();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

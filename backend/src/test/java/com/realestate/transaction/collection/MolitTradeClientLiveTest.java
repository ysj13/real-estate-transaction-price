package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * 실제 실거래가 API 를 부른다. 하루 호출 한도를 쓰므로 평소에는 돌지 않는다.
 * 실행: gradlew test -Dmolit.live=true --tests "*MolitTradeClientLiveTest"
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "molit.live", matches = "true")
class MolitTradeClientLiveTest {

    private static final TradeSource SOURCE = TradeSource.MOLIT_APARTMENT_TRADE;

    @Autowired
    private MolitTradeClient client;

    @Autowired
    private TradeCollectService tradeCollectService;

    @Autowired
    private RawStore rawStore;

    @Test
    void 강남구_한_달을_받는다() {
        List<TradeItem> items = client.fetch(SOURCE, "11680", "202610");

        System.out.println("강남구 2026-10: " + items.size() + "건");
        // 신고가 늦게 들어오거나 해제될 수 있어 정확한 건수 대신 범위로 본다 (2026-12-20 에 180건).
        assertThat(items).hasSizeGreaterThan(100);
        assertThat(items).allSatisfy(item -> {
            assertThat(item.sggCd()).isEqualTo("11680");
            assertThat(item.dealYear()).isEqualTo("2026");
            assertThat(item.dealMonth()).isEqualTo("10");
            assertThat(item.aptSeq()).isNotBlank();
        });
    }

    @Test
    void 거래가_없는_곳은_빈_목록이다() {
        assertThat(client.fetch(SOURCE, "28720", "202610")).isEmpty(); // 옹진군
    }

    /** 원본 저장까지 확인하고 되돌린다. 개발 DB 에 원본이 남지 않는다. */
    @Test
    @Transactional
    void 강남구_한_달을_두_번_수집해도_원본_행_수가_같다() {
        int first = tradeCollectService.collect(SOURCE, "11680", "202610");
        int second = tradeCollectService.collect(SOURCE, "11680", "202610");

        List<String> payloads = rawStore.findPayloads(SOURCE.name(), "11680-202610");
        System.out.println("강남구 2026-10 원본: " + first + "건, 다시 수집 후 " + payloads.size() + "행");
        assertThat(first).isGreaterThan(100);
        assertThat(payloads).hasSize(second);
    }
}

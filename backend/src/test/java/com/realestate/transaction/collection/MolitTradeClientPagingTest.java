package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 쪽 나눔. 실제 호출 대신 만든 응답을 쪽 번호별로 돌려준다. */
class MolitTradeClientPagingTest {

    private final MolitTradeClient client = new MolitTradeClient("test-key");

    @Test
    void 한_쪽에_다_들어오면_한_번만_부른다() {
        List<Integer> calls = new ArrayList<>();

        List<AptTradeItem> items = client.fetchAllPages(pageNo -> {
            calls.add(pageNo);
            return page(2, 2);
        });

        assertThat(items).hasSize(2);
        assertThat(calls).containsExactly(1);
    }

    @Test
    void 전체_건수만큼_모일_때까지_다음_쪽을_받는다() {
        List<Integer> calls = new ArrayList<>();

        List<AptTradeItem> items = client.fetchAllPages(pageNo -> {
            calls.add(pageNo);
            return page(pageNo < 3 ? 2 : 1, 5);
        });

        assertThat(items).hasSize(5);
        assertThat(calls).containsExactly(1, 2, 3);
    }

    @Test
    void 거래가_없으면_빈_목록이다() {
        assertThat(client.fetchAllPages(pageNo -> page(0, 0))).isEmpty();
    }

    @Test
    void 다_모으기_전에_빈_쪽이_오면_예외를_던진다() {
        assertThatThrownBy(() -> client.fetchAllPages(pageNo -> page(pageNo == 1 ? 2 : 0, 5)))
                .isInstanceOf(MolitApiException.class)
                .hasMessageContaining("전체 5건 중 2건");
    }

    private byte[] page(int itemCount, int totalCount) {
        String items = "<item><aptSeq>00000-1</aptSeq><aptNm>테스트</aptNm></item>".repeat(itemCount);
        return ("<response><header><resultCode>000</resultCode><resultMsg>OK</resultMsg></header><body><items>"
                + items + "</items><numOfRows>1000</numOfRows><pageNo>1</pageNo><totalCount>" + totalCount
                + "</totalCount></body></response>").getBytes(StandardCharsets.UTF_8);
    }
}

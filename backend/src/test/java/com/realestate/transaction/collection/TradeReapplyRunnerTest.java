package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.realestate.transaction.collection.TradeApplyService.ApplyResult;
import com.realestate.transaction.collection.TradeReapplyRunner.Progress;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/** 원본의 묶음을 차례로 다시 반영하는지 확인한다. 원본 읽기와 반영은 가짜로 바꿔서 DB 와 Spring 을 쓰지 않는다. */
class TradeReapplyRunnerTest {

    private static final TradeSource SOURCE = TradeSource.MOLIT_APARTMENT_TRADE;

    private final RawStore rawStore = mock(RawStore.class);
    private final TradeApplyService tradeApplyService = mock(TradeApplyService.class);
    private final TradeReapplyRunner runner = new TradeReapplyRunner(rawStore, tradeApplyService);

    @Test
    void 원본에_있는_묶음을_읽은_순서대로_반영한다() {
        given(rawStore.findRequestKeys(SOURCE.name()))
                .willReturn(List.of("00000-202609", "00000-202610", "00001-202609"));
        given(tradeApplyService.apply(any(), anyString(), anyString())).willReturn(new ApplyResult(0, 0));

        runner.run();

        InOrder order = inOrder(tradeApplyService);
        order.verify(tradeApplyService).apply(SOURCE, "00000", "202609");
        order.verify(tradeApplyService).apply(SOURCE, "00000", "202610");
        order.verify(tradeApplyService).apply(SOURCE, "00001", "202609");
        verifyNoMoreInteractions(tradeApplyService);
    }

    @Test
    void 끝나면_묶음_수와_거래_수와_건물에_붙은_수를_더해_남긴다() {
        given(rawStore.findRequestKeys(SOURCE.name())).willReturn(List.of("00000-202609", "00000-202610"));
        given(tradeApplyService.apply(SOURCE, "00000", "202609")).willReturn(new ApplyResult(5, 3));
        given(tradeApplyService.apply(SOURCE, "00000", "202610")).willReturn(new ApplyResult(7, 6));

        runner.run();

        assertThat(runner.progress()).isEqualTo(new Progress(2, 2, 12, 9, "끝까지 처리함"));
    }

    @Test
    void 원본이_없으면_아무것도_반영하지_않고_끝난다() {
        given(rawStore.findRequestKeys(SOURCE.name())).willReturn(List.of());

        runner.run();

        assertThat(runner.progress()).isEqualTo(new Progress(0, 0, 0, 0, "끝까지 처리함"));
        verify(tradeApplyService, never()).apply(any(), anyString(), anyString());
    }

    @Test
    void 한_묶음이_실패하면_어느_묶음에서_왜_멈췄는지_남기고_멈춘다() {
        given(rawStore.findRequestKeys(SOURCE.name()))
                .willReturn(List.of("00000-202609", "00000-202610", "00000-202611"));
        given(tradeApplyService.apply(SOURCE, "00000", "202609")).willReturn(new ApplyResult(5, 3));
        given(tradeApplyService.apply(SOURCE, "00000", "202610")).willThrow(new IllegalArgumentException("필수 값 umdNm 이 없습니다"));

        runner.run();

        Progress progress = runner.progress();
        assertThat(progress.totalBatches()).isEqualTo(3);
        assertThat(progress.doneBatches()).isEqualTo(1);
        assertThat(progress.tradeCount()).isEqualTo(5);
        assertThat(progress.linkedCount()).isEqualTo(3);
        assertThat(progress.stopReason()).contains("00000-202610").contains("필수 값 umdNm 이 없습니다");
        verify(tradeApplyService, never()).apply(SOURCE, "00000", "202611");
    }

    @Test
    void 조회_조건이_시군구코드와_계약년월_모양이_아니면_거기서_멈춘다() {
        given(rawStore.findRequestKeys(SOURCE.name())).willReturn(List.of("00000202609", "00000-202610"));

        runner.run();

        assertThat(runner.progress().doneBatches()).isZero();
        assertThat(runner.progress().stopReason()).contains("00000202609");
        verify(tradeApplyService, never()).apply(any(), anyString(), anyString());
    }

    @Test
    void 중지를_요청하면_하던_묶음까지만_하고_멈춘다() {
        given(rawStore.findRequestKeys(SOURCE.name()))
                .willReturn(List.of("00000-202609", "00000-202610", "00000-202611"));
        given(tradeApplyService.apply(SOURCE, "00000", "202609")).willAnswer(invocation -> {
            runner.requestStop();
            return new ApplyResult(5, 3);
        });

        runner.run();

        assertThat(runner.progress()).isEqualTo(new Progress(3, 1, 5, 3, "중지 요청으로 멈춤"));
        verify(tradeApplyService, never()).apply(SOURCE, "00000", "202610");
    }

    @Test
    void 도는_동안에는_멈춘_이유가_비어_있고_끝난_묶음_수가_늘어난다() {
        given(rawStore.findRequestKeys(SOURCE.name())).willReturn(List.of("00000-202609", "00000-202610"));
        given(tradeApplyService.apply(SOURCE, "00000", "202609")).willReturn(new ApplyResult(5, 3));
        Progress[] seen = new Progress[1];
        given(tradeApplyService.apply(SOURCE, "00000", "202610")).willAnswer(invocation -> {
            seen[0] = runner.progress();
            return new ApplyResult(7, 6);
        });

        runner.run();

        assertThat(seen[0]).isEqualTo(new Progress(2, 1, 5, 3, null));
    }
}

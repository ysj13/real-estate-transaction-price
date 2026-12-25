package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.realestate.transaction.collection.CollectionJobStore.FailedJob;
import com.realestate.transaction.collection.TradeApplyService.ApplyResult;
import com.realestate.transaction.domain.HousingType;
import java.time.YearMonth;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * 작업 상태가 바르게 바뀌는지 개발 DB 에서 확인한다. 호출과 반영은 가짜로 바꾸고, 테스트가 끝나면 되돌린다.
 * 진짜 수집 대상은 잠시 끄고 테스트용 시군구(00000) 하나만 켠다.
 */
@SpringBootTest
@Transactional
class CollectionRunnerTest {

    private static final YearMonth MONTH = YearMonth.of(2099, 12);
    private static final TradeSource SOURCE = TradeSource.MOLIT_APARTMENT_TRADE;

    @Autowired
    private CollectionRunner collectionRunner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private TradeCollectService tradeCollectService;

    @MockitoBean
    private TradeApplyService tradeApplyService;

    @BeforeEach
    void 테스트용_수집_대상만_켠다() {
        jdbcTemplate.update("update collection_target set is_active = false");
        jdbcTemplate.update("update collection_job set status = 'SUCCEEDED' where status = 'PENDING'");
        jdbcTemplate.update("insert into collection_target (sigungu_code, name) values ('00000', '테스트')");
    }

    @Test
    void 켜져_있는_수집_대상마다_달별_작업을_만든다() {
        int enqueued = collectionRunner.enqueue(TradeKind.SALE, HousingType.APT, MONTH.minusMonths(2), MONTH);

        assertThat(enqueued).isEqualTo(3);
        assertThat(statusOf("209912")).isEqualTo("PENDING");
    }

    @Test
    void 성공하면_건수와_함께_성공으로_기록한다() {
        collectionRunner.enqueue(TradeKind.SALE, HousingType.APT, MONTH, MONTH);
        given(tradeApplyService.apply(SOURCE, "00000", "209912")).willReturn(new ApplyResult(7, 3));

        String reason = collectionRunner.runPendingJobs();

        assertThat(reason).contains("대기 작업 없음");
        assertThat(statusOf("209912")).isEqualTo("SUCCEEDED");
        assertThat(jdbcTemplate.queryForObject(
                "select item_count from collection_job where sigungu_code = '00000'", Integer.class)).isEqualTo(7);
    }

    @Test
    void 하루_한도에_걸리면_작업을_대기로_돌리고_멈춘다() {
        collectionRunner.enqueue(TradeKind.SALE, HousingType.APT, MONTH.minusMonths(1), MONTH);
        given(tradeCollectService.collect(any(), anyString(), anyString()))
                .willThrow(new MolitDailyLimitExceededException("서비스 요청제한횟수 초과에러"));

        String reason = collectionRunner.runPendingJobs();

        assertThat(reason).contains("하루 호출 한도");
        assertThat(statusOf("209912")).isEqualTo("PENDING");
        assertThat(statusOf("209911")).isEqualTo("PENDING");
        verify(tradeApplyService, never()).apply(any(), anyString(), anyString());
    }

    @Test
    void 다시_만들면_성공했던_작업도_대기로_돌아간다() {
        collectionRunner.enqueue(TradeKind.SALE, HousingType.APT, MONTH, MONTH);
        given(tradeApplyService.apply(SOURCE, "00000", "209912")).willReturn(new ApplyResult(0, 0));
        collectionRunner.runPendingJobs();
        assertThat(statusOf("209912")).isEqualTo("SUCCEEDED");

        collectionRunner.enqueue(TradeKind.SALE, HousingType.APT, MONTH, MONTH);

        assertThat(statusOf("209912")).isEqualTo("PENDING");
    }

    @Test
    void 실패한_작업을_보여_주고_다시_대기로_돌린다() {
        collectionRunner.enqueue(TradeKind.SALE, HousingType.APT, MONTH, MONTH);
        jdbcTemplate.update(
                "update collection_job set status = 'FAILED', error_message = '테스트 오류' where sigungu_code = '00000'");

        assertThat(collectionRunner.jobCounts().get(SOURCE.name())).containsKey("FAILED");
        assertThat(collectionRunner.failedJobs(50)).contains(new FailedJob(SOURCE.name(), "00000", "209912", "테스트 오류"));

        collectionRunner.retryFailed();

        assertThat(statusOf("209912")).isEqualTo("PENDING");
        assertThat(collectionRunner.failedJobs(50)).doesNotContain(new FailedJob(SOURCE.name(), "00000", "209912", "테스트 오류"));
    }

    private String statusOf(String dealYearMonth) {
        return jdbcTemplate.queryForObject(
                "select status from collection_job where sigungu_code = '00000' and deal_year_month = ?",
                String.class, dealYearMonth);
    }
}

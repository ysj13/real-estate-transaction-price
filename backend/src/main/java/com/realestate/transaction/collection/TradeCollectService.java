package com.realestate.transaction.collection;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * 실거래가 수집의 앞부분: 호출 → 원본 저장.
 * 서비스 테이블 반영은 {@link TradeApplyService}, 작업 기록과 재시도는 {@link CollectionRunner} 가 한다.
 */
@Service
@RequiredArgsConstructor
public class TradeCollectService {

    /** raw.api_response.source 와 collection_job.source 에 넣는 값 */
    public static final String SOURCE = "MOLIT_APARTMENT_TRADE";

    private final MolitTradeClient molitTradeClient;
    private final RawStore rawStore;

    /** 원본은 응답 필드 이름과 값을 그대로 담아야 해서 애플리케이션 설정의 영향을 받지 않는 전용 변환기를 쓴다. */
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    /**
     * 한 시군구의 한 계약월을 받아 원본으로 저장한다. 이미 있던 그 달의 원본은 새로 받은 것으로 바뀐다.
     * API 호출은 트랜잭션 밖에서 하고, 저장만 트랜잭션으로 묶는다 (호출이 실패하면 기존 원본은 그대로다).
     *
     * @return 저장한 건수
     * @throws MolitDailyLimitExceededException 하루 호출 한도를 넘었을 때
     * @throws MolitApiException 그 밖의 호출 오류
     */
    public int collect(String sigunguCode, String dealYearMonth) {
        List<AptTradeItem> items = molitTradeClient.fetch(sigunguCode, dealYearMonth);
        List<String> payloads = items.stream()
                .map(jsonMapper::writeValueAsString)
                .toList();
        return rawStore.replace(SOURCE, requestKeyOf(sigunguCode, dealYearMonth), payloads);
    }

    /** 원본의 조회 조건. 예: 11680-202610 */
    public static String requestKeyOf(String sigunguCode, String dealYearMonth) {
        return sigunguCode + "-" + dealYearMonth;
    }

    /** requestKeyOf 의 반대. {시군구 코드, 계약년월} 로 나눈다. */
    static String[] splitRequestKey(String requestKey) {
        String[] parts = requestKey.split("-", 2);
        if (parts.length != 2) {
            throw new IllegalStateException("조회 조건이 시군구코드-계약년월 모양이 아닙니다: " + requestKey);
        }
        return parts;
    }
}

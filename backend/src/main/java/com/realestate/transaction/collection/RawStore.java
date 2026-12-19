package com.realestate.transaction.collection;

import java.util.List;

/**
 * 외부 API 응답을 받은 그대로 보존하는 원본 저장소 (원본 층).
 * 읽는 곳은 변환 서비스뿐이다. 화면용 서비스와 API 는 쓰지 않는다.
 * 지금 구현은 PostgreSQL 하나이고, 저장소를 바꿔야 하면 구현만 교체한다.
 */
public interface RawStore {

    /**
     * 같은 (source, requestKey) 의 기존 원본을 모두 지우고 새로 넣는다. 여러 번 실행해도 결과가 같다.
     *
     * @param source     어떤 API 인지. 예: MOLIT_APARTMENT_TRADE
     * @param requestKey 조회 조건. 예: 11680-202610
     * @param payloads   응답 항목 1건씩의 JSON 문자열
     * @return 넣은 건수
     */
    int replace(String source, String requestKey, List<String> payloads);

    /** 한 조회 조건의 원본을 넣은 순서대로 읽는다. 없으면 빈 목록. */
    List<String> findPayloads(String source, String requestKey);
}

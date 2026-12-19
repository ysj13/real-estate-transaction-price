package com.realestate.transaction.collection;

import java.net.URI;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 국토교통부 아파트 매매 실거래가 상세 자료 API 를 호출한다.
 * 한 번 호출이 시군구 하나의 한 계약월이다. 저장과 변환은 하지 않는다.
 */
@Component
public class MolitTradeClient {

    private static final String ENDPOINT =
            "https://apis.data.go.kr/1613000/RTMSDataSvcAptTradeDev/getRTMSDataSvcAptTradeDev";

    /** 한 번에 요청하는 건수. 수도권 시군구의 한 달 최대가 775건(2026-12 확인)이라 한 번에 다 받는다. */
    private static final int NUM_OF_ROWS = 1000;

    private final RestClient restClient = RestClient.create();
    private final AptTradeResponseParser parser = new AptTradeResponseParser();
    private final String serviceKey;

    public MolitTradeClient(@Value("${molit.service-key}") String serviceKey) {
        this.serviceKey = serviceKey;
    }

    /**
     * 한 시군구의 한 계약월 거래를 모두 받는다. 거래가 없으면 빈 목록.
     *
     * @param sigunguCode   법정동 시군구 코드 5자리. 예: 11680
     * @param dealYearMonth 계약년월 YYYYMM. 예: 202610
     * @throws MolitDailyLimitExceededException 하루 호출 한도를 넘었을 때
     * @throws MolitApiException 그 밖의 오류
     */
    public List<AptTradeItem> fetch(String sigunguCode, String dealYearMonth) {
        if (serviceKey == null || serviceKey.isBlank()) {
            throw new MolitApiException(null, "MOLIT_SERVICE_KEY 가 설정되지 않았습니다");
        }

        byte[] body;
        try {
            // 오류일 때도 본문에 원인이 들어 있어서(403 + XML) 상태 코드와 상관없이 본문을 읽는다.
            // 문자열이 아니라 바이트로 받아 XML 선언의 인코딩대로 읽게 한다.
            body = restClient.get()
                    .uri(uriOf(sigunguCode, dealYearMonth))
                    .exchange((request, response) -> response.getBody().readAllBytes());
        } catch (RestClientException e) {
            // 예외 메시지에 주소(인증키 포함)가 들어갈 수 있어 원인 예외를 붙이지 않는다.
            throw new MolitApiException(null,
                    "호출에 실패했습니다 (" + sigunguCode + ", " + dealYearMonth + "): " + e.getClass().getSimpleName());
        }
        return parser.parse(body);
    }

    /**
     * .env 의 인증키는 이미 URL 인코딩된 값이다. 주소를 만드는 도구에 맡기면 % 가 한 번 더 인코딩돼 403 이 나므로
     * 완성된 문자열로 URI 를 직접 만든다.
     */
    private URI uriOf(String sigunguCode, String dealYearMonth) {
        return URI.create(ENDPOINT
                + "?serviceKey=" + serviceKey
                + "&LAWD_CD=" + sigunguCode
                + "&DEAL_YMD=" + dealYearMonth
                + "&pageNo=1"
                + "&numOfRows=" + NUM_OF_ROWS);
    }
}

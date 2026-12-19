package com.realestate.transaction.collection;

import java.nio.charset.StandardCharsets;
import java.util.List;
import tools.jackson.core.JacksonException;
import tools.jackson.dataformat.xml.XmlMapper;

/**
 * 실거래가 API 의 XML 응답을 항목 목록으로 바꾼다. 스프링 없이 쓸 수 있어 테스트하기 쉽다.
 * 응답은 두 가지 모양으로 온다.
 * - 정상 경로: {@code <response>} (header 의 resultCode 로 성공 여부를 본다)
 * - 공공데이터포털 관문에서 막힌 경우: {@code <OpenAPI_ServiceResponse>} (키 오류, 호출 한도 초과 등)
 */
public class AptTradeResponseParser {

    private static final String SUCCESS_CODE = "000";
    private static final String GATEWAY_ERROR_ROOT = "OpenAPI_ServiceResponse";

    private final XmlMapper xmlMapper = XmlMapper.builder().build();

    /** 응답 한 쪽. totalCount 는 조건에 맞는 전체 건수라 items 보다 클 수 있다. */
    public record Page(List<AptTradeItem> items, int totalCount) {
    }

    /**
     * 한 번에 다 받은 응답을 읽는다. 전체 건수와 받은 건수가 다르면 오류다.
     *
     * @throws MolitDailyLimitExceededException 하루 호출 한도를 넘었을 때
     * @throws MolitApiException 그 밖의 오류, 읽을 수 없는 응답, 한 번에 다 받지 못한 응답
     */
    public List<AptTradeItem> parse(byte[] xml) {
        Page page = parsePage(xml);
        if (page.totalCount() != page.items().size()) {
            throw new MolitApiException(null,
                    "전체 " + page.totalCount() + "건 중 " + page.items().size() + "건만 받았습니다");
        }
        return page.items();
    }

    /**
     * 응답 한 쪽을 읽는다. 전체를 다 받았는지는 부르는 쪽이 totalCount 로 확인한다.
     *
     * @throws MolitDailyLimitExceededException 하루 호출 한도를 넘었을 때
     * @throws MolitApiException 그 밖의 오류, 읽을 수 없는 응답
     */
    public Page parsePage(byte[] xml) {
        if (new String(xml, StandardCharsets.UTF_8).contains(GATEWAY_ERROR_ROOT)) {
            GatewayError error = read(xml, GatewayError.class);
            throw toException(error.cmmMsgHeader().returnReasonCode(), error.cmmMsgHeader().returnAuthMsg());
        }

        AptTradeResponse response = read(xml, AptTradeResponse.class);
        if (response.header() == null) {
            throw new MolitApiException(null, "응답에 header 가 없습니다");
        }
        if (!SUCCESS_CODE.equals(response.header().resultCode())) {
            throw toException(response.header().resultCode(), response.header().resultMsg());
        }
        int totalCount = response.body() == null ? 0 : response.body().totalCount();
        return new Page(response.itemList(), totalCount);
    }

    private <T> T read(byte[] xml, Class<T> type) {
        try {
            return xmlMapper.readValue(xml, type);
        } catch (JacksonException e) {
            throw new MolitApiException("실거래가 API 응답을 읽지 못했습니다", e);
        }
    }

    private MolitApiException toException(String resultCode, String message) {
        if (MolitDailyLimitExceededException.RESULT_CODE.equals(resultCode)) {
            return new MolitDailyLimitExceededException(message);
        }
        return new MolitApiException(resultCode, message);
    }

    /** 공공데이터포털 관문의 오류 응답. */
    record GatewayError(CmmMsgHeader cmmMsgHeader) {
        record CmmMsgHeader(String errMsg, String returnAuthMsg, String returnReasonCode) {
        }
    }
}

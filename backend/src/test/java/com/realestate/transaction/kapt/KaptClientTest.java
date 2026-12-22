package com.realestate.transaction.kapt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

/** 실제 호출 없이 응답 읽기만 본다. 응답 모양은 2026-12-22 에 받은 것을 줄여 쓴 것이다. */
class KaptClientTest {

    @Test
    void 단지_목록을_읽는다() {
        String json = """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
                 "body":{"items":[
                   {"kaptCode":"A10022859","kaptName":"디에이치퍼스티어아이파크","bjdCode":"1168010300","as1":"서울특별시","as4":null},
                   {"kaptCode":"A10023348","kaptName":"개포자이프레지던스","bjdCode":"1168010300"}],
                  "numOfRows":1000,"pageNo":1,"totalCount":2}}}
                """;

        List<KaptClient.ListItem> items = KaptClient.parseList(KaptClient.bodyOf(json));

        assertThat(items).containsExactly(
                new KaptClient.ListItem("A10022859", "디에이치퍼스티어아이파크", "1168010300"),
                new KaptClient.ListItem("A10023348", "개포자이프레지던스", "1168010300"));
    }

    @Test
    void 오류_응답은_예외로_바꾼다() {
        String httpError = """
                {"OpenAPI_ServiceResponse":{"cmmMsgHeader":{"errMsg":"HTTP_ERROR","returnAuthMsg":"HTTP 에러","returnReasonCode":"04"}}}
                """;
        String limitXml = "<OpenAPI_ServiceResponse><cmmMsgHeader><errMsg>SERVICE ERROR</errMsg>"
                + "<returnAuthMsg>LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR</returnAuthMsg>"
                + "<returnReasonCode>22</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>";

        assertThatThrownBy(() -> KaptClient.bodyOf(httpError))
                .isInstanceOf(KaptApiException.class).isNotInstanceOf(KaptLimitExceededException.class)
                .hasMessageContaining("04");
        assertThatThrownBy(() -> KaptClient.bodyOf(limitXml)).isInstanceOf(KaptLimitExceededException.class);
        assertThatThrownBy(() -> KaptClient.bodyOf("서비스 점검 중")).isInstanceOf(KaptApiException.class);
    }
}

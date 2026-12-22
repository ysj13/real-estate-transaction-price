package com.realestate.transaction.kapt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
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
    void 기본정보를_읽는다() {
        String json = """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
                 "body":{"item":{"kaptCode":"A10022859","kaptName":"디에이치퍼스티어아이파크",
                   "kaptAddr":"서울특별시 강남구 개포동 660-4 디에이치퍼스티어아이파크","kaptDongCnt":"74","kaptdaCnt":6702.0,
                   "doroJuso":"서울특별시 강남구 개포로 310","kaptUsedate":"20231129","hoCnt":6702,"bjdCode":"1168010300"}}}}
                """;

        KaptClient.Basis basis = KaptClient.parseBasis(KaptClient.bodyOf(json)).orElseThrow();

        assertThat(basis.address()).isEqualTo("서울특별시 강남구 개포동 660-4 디에이치퍼스티어아이파크");
        assertThat(basis.jibun()).isEqualTo("660-4");
        assertThat(basis.roadAddress()).isEqualTo("서울특별시 강남구 개포로 310");
        assertThat(basis.householdCount()).isEqualTo(6702);
        assertThat(basis.hoCount()).isEqualTo(6702);
        assertThat(basis.dongCount()).isEqualTo(74);
        assertThat(basis.approvedDate()).isEqualTo(LocalDate.of(2023, 11, 29));
        assertThat(basis.raw()).contains("\"kaptCode\":\"A10022859\"");
    }

    @Test
    void 상세정보에서_지상과_지하_주차대수를_더한다() {
        String json = """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
                 "body":{"item":{"kaptCode":"A10022859","kaptdPcnt":"250","kaptdPcntu":"12904"}}}}
                """;

        assertThat(KaptClient.parseDetail(KaptClient.bodyOf(json)).orElseThrow().parkingCount()).isEqualTo(13154);
    }

    @Test
    void 단지가_없으면_비어_있다() {
        String json = """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},"body":{"item":{}}}}
                """;

        assertThat(KaptClient.parseBasis(KaptClient.bodyOf(json))).isEmpty();
        assertThat(KaptClient.parseDetail(KaptClient.bodyOf(json))).isEmpty();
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

    @Test
    void 주소에서_지번을_뽑는다() {
        assertThat(KaptClient.jibunOf("서울특별시 강남구 개포동 660-4 디에이치퍼스티어아이파크")).isEqualTo("660-4");
        assertThat(KaptClient.jibunOf("서울특별시 구로구 구로동 1279- 우민늘푸른아파트")).isEqualTo("1279");
        assertThat(KaptClient.jibunOf("경기도 화성효행구 봉담읍 와우리 237 봉담신일해피트리2차")).isEqualTo("237");
        assertThat(KaptClient.jibunOf("경기도 양평군 강상면 병산리 산12-3 어느아파트")).isEqualTo("산12-3");
        assertThat(KaptClient.jibunOf("서울특별시 도봉구 창동 창동삼성")).isNull();
        assertThat(KaptClient.jibunOf(null)).isNull();
    }
}

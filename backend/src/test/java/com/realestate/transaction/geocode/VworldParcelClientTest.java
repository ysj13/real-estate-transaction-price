package com.realestate.transaction.geocode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 응답 읽기. API 를 부르지 않는다. 응답 모양은 브이월드 2D데이터 API 2.0 의 GetFeature 응답을 줄인 것이다. */
class VworldParcelClientTest {

    @Test
    void 찾으면_첫_필지의_도형을_그대로_돌려준다() {
        Optional<String> boundary = VworldParcelClient.parse("""
                {"response":{"status":"OK","result":{"featureCollection":{"type":"FeatureCollection","features":[
                  {"type":"Feature","geometry":{"type":"MultiPolygon","coordinates":[[[[127.01,37.51],[127.02,37.51],[127.02,37.52],[127.01,37.51]]]]}}
                ]}}}}
                """);

        assertThat(boundary).isPresent();
        assertThat(boundary.get()).contains("\"type\":\"MultiPolygon\"").contains("127.01");
    }

    @Test
    void 못_찾으면_비어_있다() {
        assertThat(VworldParcelClient.parse("{\"response\":{\"status\":\"NOT_FOUND\"}}")).isEmpty();
    }

    @Test
    void 찾았다고_했는데_도형이_없으면_비어_있다() {
        assertThat(VworldParcelClient.parse("""
                {"response":{"status":"OK","result":{"featureCollection":{"features":[]}}}}
                """)).isEmpty();
    }

    @Test
    void 하루_한도_초과는_따로_구분한다() {
        assertThatThrownBy(() -> VworldParcelClient.parse("""
                {"response":{"status":"ERROR","error":{"level":"1","code":"OVER_REQUEST_LIMIT","text":"한도 초과"}}}
                """)).isInstanceOf(VworldLimitExceededException.class);
    }

    @Test
    void 그_밖의_오류는_코드와_함께_예외로_바꾼다() {
        assertThatThrownBy(() -> VworldParcelClient.parse("""
                {"response":{"status":"ERROR","error":{"level":"1","code":"INCORRECT_KEY","text":"인증키 오류"}}}
                """)).isInstanceOf(VworldApiException.class).hasMessageContaining("INCORRECT_KEY");
    }
}

package com.realestate.transaction.geocode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.realestate.transaction.geocode.VworldGeocodeClient.Point;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 응답 읽기. API 를 부르지 않는다. 응답 모양은 브이월드 지오코더 2.0 명세를 따라 만든 것이다. */
class VworldGeocodeClientTest {

    @Test
    void 찾으면_y_를_위도로_x_를_경도로_읽는다() {
        Optional<Point> point = VworldGeocodeClient.parse("""
                {"response":{"status":"OK","result":{"crs":"EPSG:4326","point":{"x":"127.045573","y":"37.519283"}}}}
                """);

        assertThat(point).isPresent();
        assertThat(point.get().latitude()).isEqualByComparingTo("37.519283");
        assertThat(point.get().longitude()).isEqualByComparingTo("127.045573");
    }

    @Test
    void 못_찾으면_비어_있다() {
        assertThat(VworldGeocodeClient.parse("{\"response\":{\"status\":\"NOT_FOUND\"}}")).isEmpty();
    }

    @Test
    void 하루_한도_초과는_따로_구분한다() {
        assertThatThrownBy(() -> VworldGeocodeClient.parse("""
                {"response":{"status":"ERROR","error":{"level":"1","code":"OVER_REQUEST_LIMIT","text":"한도 초과"}}}
                """)).isInstanceOf(VworldLimitExceededException.class);
    }

    @Test
    void 그_밖의_오류는_코드와_함께_예외로_바꾼다() {
        assertThatThrownBy(() -> VworldGeocodeClient.parse("""
                {"response":{"status":"ERROR","error":{"level":"1","code":"INVALID_KEY","text":"등록되지 않은 인증키"}}}
                """)).isInstanceOf(VworldApiException.class).hasMessageContaining("INVALID_KEY");
    }

    @Test
    void JSON_이_아니면_예외를_던진다() {
        assertThatThrownBy(() -> VworldGeocodeClient.parse("<html>")).isInstanceOf(VworldApiException.class);
    }
}

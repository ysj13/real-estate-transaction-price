package com.realestate.transaction.geocode;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ParcelUnionTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void 맞닿은_필지는_하나의_다각형으로_합친다() {
        String merged = ParcelUnion.union(List.of(square(127.0, 37.0), square(127.001, 37.0)));

        JsonNode coordinates = JSON.readTree(merged).path("coordinates");
        assertThat(JSON.readTree(merged).path("type").asString()).isEqualTo("MultiPolygon");
        assertThat(coordinates).hasSize(1);
        // 사이의 선이 사라져 네 모서리(와 닫는 점)만 남는다
        assertThat(coordinates.path(0).path(0).size()).isLessThanOrEqualTo(7);
    }

    @Test
    void 떨어진_필지는_다각형_두_개로_남는다() {
        String merged = ParcelUnion.union(List.of(square(127.0, 37.0), square(127.005, 37.0)));

        assertThat(JSON.readTree(merged).path("coordinates")).hasSize(2);
    }

    @Test
    void 읽을_수_없는_도형만_있으면_null() {
        assertThat(ParcelUnion.union(List.of("{}", "깨진 글"))).isNull();
    }

    @Test
    void 도형까지의_거리를_어림한다() {
        // 경도 0.001도는 위도 37도에서 약 89m
        double distance = ParcelUnion.distanceMeters(square(127.0, 37.0), 37.0005, 127.0015);

        assertThat(distance).isBetween(80.0, 100.0);
        assertThat(ParcelUnion.distanceMeters("{}", 37, 127)).isInfinite();
    }

    /** 왼쪽 아래 모서리가 (x, y) 이고 한 변이 0.001도인 정사각형. */
    static String square(double x, double y) {
        double x2 = x + 0.001;
        double y2 = y + 0.001;
        return "{\"type\":\"MultiPolygon\",\"coordinates\":[[[[%s,%s],[%s,%s],[%s,%s],[%s,%s],[%s,%s]]]]}"
                .formatted(x, y, x2, y, x2, y2, x, y2, x, y);
    }
}

package com.realestate.transaction.building;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ParcelUnionTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void 맞닿은_필지는_하나의_다각형으로_합친다() {
        String merged = union(square(127.0, 37.0), square(127.001, 37.0));

        JsonNode coordinates = JSON.readTree(merged).path("coordinates");
        assertThat(JSON.readTree(merged).path("type").asString()).isEqualTo("MultiPolygon");
        assertThat(coordinates).hasSize(1);
        // 사이의 선이 사라져 네 모서리(와 닫는 점)만 남는다
        assertThat(coordinates.path(0).path(0).size()).isLessThanOrEqualTo(7);
    }

    @Test
    void 한_필지의_변_중간에_이웃_필지의_꼭짓점이_놓여도_한_조각으로_합친다() {
        // 왼쪽 필지의 비스듬한 오른쪽 변 (127.001, 37.0) → (127.0013, 37.001) 을 오른쪽 필지와 같이 쓴다.
        // 오른쪽 필지에만 그 변 중간에 꼭짓점이 하나 더 있고, 소수 7자리로 반올림되어 변에서 1mm 쯤 오른쪽으로 벗어나 있다
        String left = polygon("[127.0,37.0],[127.001,37.0],[127.0013,37.001],[127.0,37.001],[127.0,37.0]");
        String right = polygon(
                "[127.001,37.0],[127.002,37.0],[127.002,37.001],[127.0013,37.001],[127.0011,37.0003333],[127.001,37.0]");

        JsonNode coordinates = JSON.readTree(union(left, right)).path("coordinates");

        // 두 조각으로 남지도, 사이에 가느다란 구멍이 생기지도 않는다
        assertThat(coordinates).hasSize(1);
        assertThat(coordinates.path(0)).hasSize(1);
    }

    @Test
    void 떨어진_필지는_다각형_두_개로_남는다() {
        String merged = union(square(127.0, 37.0), square(127.005, 37.0));

        assertThat(JSON.readTree(merged).path("coordinates")).hasSize(2);
    }

    @Test
    void 읽을_수_없는_도형만_있으면_null() {
        assertThat((Object) ParcelUnion.merge(List.of("{}", "깨진 글"))).isNull();
    }

    @Test
    void 좌표는_소수_7자리로_적는다() {
        String merged = union(polygon("[127.00000004,37.0],[127.001,37.0],[127.001,37.00100006],[127.00000004,37.0]"));

        assertThat(merged).contains("[127.0,37.0]").contains("[127.001,37.0010001]").doesNotContain("00004").doesNotContain("00006");
    }

    /** 경계들을 합쳐 다시 경계 문자열로 적는다. */
    private static String union(String... boundaries) {
        return ParcelUnion.write(ParcelUnion.merge(List.of(boundaries)));
    }

    /** 왼쪽 아래 모서리가 (x, y) 이고 한 변이 0.001도인 정사각형. */
    static String square(double x, double y) {
        double x2 = x + 0.001;
        double y2 = y + 0.001;
        return polygon("[%s,%s],[%s,%s],[%s,%s],[%s,%s],[%s,%s]".formatted(x, y, x2, y, x2, y2, x, y2, x, y));
    }

    /** 고리 하나짜리 다각형 하나가 든 경계. */
    private static String polygon(String ring) {
        return "{\"type\":\"MultiPolygon\",\"coordinates\":[[[" + ring + "]]]}";
    }
}

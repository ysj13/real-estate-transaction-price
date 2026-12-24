package com.realestate.transaction.building;

import static com.realestate.transaction.building.ParcelShapeFileReaderTest.square;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ParcelShapeTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void 고리_하나는_다각형_하나가_되고_중심은_그_가운데다() {
        // 원점(경도 127, 위도 38)에서 동쪽·북쪽으로 100m 인 정사각형
        ParcelShape shape = ParcelShape.ofRings(new double[][] {square(200_000, 600_000, 100)});

        JsonNode boundary = JSON.readTree(shape.boundary());
        assertThat(boundary.path("type").asString()).isEqualTo("MultiPolygon");
        assertThat(boundary.path("coordinates")).hasSize(1);
        assertThat(boundary.path("coordinates").path(0)).hasSize(1);
        assertThat(boundary.path("coordinates").path(0).path(0)).hasSize(5);
        // 경도·위도 순서이고 소수 7자리다
        assertThat(boundary.path("coordinates").path(0).path(0).path(0).path(0).asDouble()).isEqualTo(127.0);
        assertThat(boundary.path("coordinates").path(0).path(0).path(0).path(1).asDouble()).isEqualTo(38.0);
        // 50m 는 위도로 약 0.00045도, 위도 38도에서 경도로 약 0.00057도
        assertThat(shape.latitude().doubleValue()).isCloseTo(38.00045, within(0.00001));
        assertThat(shape.longitude().doubleValue()).isCloseTo(127.00057, within(0.00001));
        assertThat(shape.latitude().scale()).isEqualTo(6);
        assertThat(shape.longitude().scale()).isEqualTo(6);
    }

    @Test
    void 바깥_고리_안의_고리는_구멍이_된다() {
        ParcelShape shape = ParcelShape.ofRings(
                new double[][] {square(200_000, 600_000, 100), square(200_040, 600_040, 20)});

        JsonNode coordinates = JSON.readTree(shape.boundary()).path("coordinates");
        assertThat(coordinates).hasSize(1);
        assertThat(coordinates.path(0)).hasSize(2);
    }

    @Test
    void 떨어진_고리는_따로_있는_조각이_된다() {
        ParcelShape shape = ParcelShape.ofRings(
                new double[][] {square(200_000, 600_000, 10), square(200_050, 600_000, 10)});

        JsonNode coordinates = JSON.readTree(shape.boundary()).path("coordinates");
        assertThat(coordinates).hasSize(2);
        assertThat(coordinates.path(0)).hasSize(1);
        assertThat(coordinates.path(1)).hasSize(1);
    }

    @Test
    void 구멍_안의_고리는_다시_조각이_된다() {
        ParcelShape shape = ParcelShape.ofRings(new double[][] {
                square(200_000, 600_000, 100), square(200_020, 600_020, 60), square(200_040, 600_040, 20)});

        JsonNode coordinates = JSON.readTree(shape.boundary()).path("coordinates");
        assertThat(coordinates).hasSize(2);
    }

    @Test
    void 스스로_겹친_고리는_고쳐서_쓰고_중심은_도형_안쪽에_있다() {
        // 나비넥타이 꼴. 두 변이 가운데에서 엇갈린다
        double[] bowTie = {200_000, 600_000, 200_100, 600_100, 200_100, 600_000, 200_000, 600_100, 200_000, 600_000};

        ParcelShape shape = ParcelShape.ofRings(new double[][] {bowTie});

        assertThat(JSON.readTree(shape.boundary()).path("coordinates")).hasSize(2);
        assertThat(shape.latitude().doubleValue()).isCloseTo(38.00045, within(0.00001));
        assertThat(shape.longitude().doubleValue()).isCloseTo(127.00057, within(0.00001));
    }

    @Test
    void 점이_모자란_고리만_있으면_null() {
        assertThat(ParcelShape.ofRings(new double[][] {{200_000, 600_000, 200_010, 600_010, 200_000, 600_000}})).isNull();
        assertThat(ParcelShape.ofRings(new double[][] {})).isNull();
    }

    @Test
    void 같은_필지의_경계_여럿은_한_도형으로_합치고_중심도_다시_구한다() {
        ParcelShape west = ParcelShape.ofRings(new double[][] {square(200_000, 600_000, 100)});
        ParcelShape east = ParcelShape.ofRings(new double[][] {square(200_100, 600_000, 100)});

        ParcelShape merged = ParcelShape.ofBoundaries(List.of(west.boundary(), east.boundary()));

        JsonNode coordinates = JSON.readTree(merged.boundary()).path("coordinates");
        assertThat(coordinates).hasSize(1);
        assertThat(coordinates.path(0).path(0).size()).isLessThanOrEqualTo(7);
        assertThat(merged.longitude().doubleValue()).isCloseTo(127.00114, within(0.00001));
        assertThat(merged.latitude().doubleValue()).isCloseTo(38.00045, within(0.00001));
    }

    @Test
    void 읽을_수_있는_경계가_없으면_null() {
        assertThat(ParcelShape.ofBoundaries(List.of("{}"))).isNull();
    }
}

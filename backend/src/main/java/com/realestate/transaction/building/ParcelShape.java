package com.realestate.transaction.building;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.util.GeometryFixer;
import org.locationtech.jts.operation.overlayng.OverlayNG;
import org.locationtech.jts.operation.overlayng.OverlayNGRobust;

/**
 * 필지 하나의 도형, 또는 필지 여럿을 합친 도형.
 *
 * @param latitude  도형 중심의 위도. 소수 6자리
 * @param longitude 도형 중심의 경도. 소수 6자리
 * @param boundary  경계. GeoJSON MultiPolygon 문자열(경도·위도 순서, 소수 7자리)
 */
record ParcelShape(BigDecimal latitude, BigDecimal longitude, String boundary) {

    private static final GeometryFactory FACTORY = new GeometryFactory();
    /** 좌표를 맞추는 소수 자릿수 7자리. 맞닿은 필지의 같은 꼭짓점이 같은 값이 되어야 합칠 때 선이 사라진다 */
    private static final double COORDINATE_SCALE = 1e7;

    /**
     * 연속지적도의 다각형 하나를 경위도 도형으로 바꾼다.
     * 고리를 하나씩 겹쳐 가며 겹친 곳을 뺀다. 바깥 고리 안의 고리는 구멍이 되고, 떨어진 고리는 따로 있는 조각이 된다.
     *
     * @param rings 고리들. 고리 하나는 EPSG:5186 미터 좌표를 x, y, x, y 순서로 늘어놓은 것
     * @return 쓸 수 없는 도형이면 null
     */
    static ParcelShape ofRings(double[][] rings) {
        Geometry geometry = null;
        for (double[] ring : rings) {
            Geometry polygon = polygon(ring);
            if (polygon != null) {
                geometry = geometry == null
                        ? polygon
                        : OverlayNGRobust.overlay(geometry, polygon, OverlayNG.SYMDIFFERENCE);
            }
        }
        return of(geometry);
    }

    /**
     * 경계 여러 개를 한 도형으로 합친다. 같은 필지가 파일에 여러 번 나왔을 때와 건물에 속한 필지들을 합칠 때 쓴다.
     *
     * @return 쓸 수 없는 도형이면 null
     */
    static ParcelShape ofBoundaries(List<String> boundaries) {
        return of(ParcelUnion.merge(boundaries));
    }

    /** 중심은 꼭짓점 좌표로 직접 계산하지 않고 고친 도형에서 구한다. 스스로 겹친 도형은 직접 계산하면 중심이 엉뚱한 곳에 나온다. */
    private static ParcelShape of(Geometry geometry) {
        if (geometry == null || geometry.isEmpty()) {
            return null;
        }
        String boundary = ParcelUnion.write(geometry);
        if (boundary == null) {
            return null;
        }
        Coordinate center = geometry.getCentroid().getCoordinate();
        return new ParcelShape(
                BigDecimal.valueOf(center.y).setScale(6, RoundingMode.HALF_UP),
                BigDecimal.valueOf(center.x).setScale(6, RoundingMode.HALF_UP),
                boundary);
    }

    /** 고리 하나를 경위도 다각형으로 만든다. 스스로 겹치는 것처럼 올바르지 않은 고리는 고친다. 점이 모자라면 null. */
    private static Geometry polygon(double[] ring) {
        int points = ring.length / 2;
        if (points < 3) {
            return null;
        }
        boolean closed = ring[0] == ring[2 * points - 2] && ring[1] == ring[2 * points - 1];
        Coordinate[] coordinates = new Coordinate[closed ? points : points + 1];
        for (int i = 0; i < points; i++) {
            double[] longitudeLatitude = Epsg5186.toLongitudeLatitude(ring[2 * i], ring[2 * i + 1]);
            coordinates[i] = new Coordinate(
                    Math.round(longitudeLatitude[0] * COORDINATE_SCALE) / COORDINATE_SCALE,
                    Math.round(longitudeLatitude[1] * COORDINATE_SCALE) / COORDINATE_SCALE);
        }
        if (!closed) {
            coordinates[points] = coordinates[0].copy();
        }
        if (coordinates.length < 4) {
            return null;
        }
        Polygon polygon = FACTORY.createPolygon(coordinates);
        return polygon.isValid() ? polygon : GeometryFixer.fix(polygon);
    }
}

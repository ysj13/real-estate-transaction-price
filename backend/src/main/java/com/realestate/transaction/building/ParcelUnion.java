package com.realestate.transaction.building;

import java.util.ArrayList;
import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.PrecisionModel;
import org.locationtech.jts.geom.util.GeometryFixer;
import org.locationtech.jts.operation.overlayng.UnaryUnionNG;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 필지 경계 여러 개를 하나의 도형으로 합친다. 맞닿은 필지 사이의 선이 사라져 건물 바깥 테두리만 남는다.
 * 경계는 GeoJSON MultiPolygon 문자열(경도·위도 순서)로 읽고 적는다.
 */
final class ParcelUnion {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final GeometryFactory FACTORY = new GeometryFactory();
    /** 좌표를 적는 소수 자릿수 7자리. 1cm 쯤이다 */
    private static final double COORDINATE_SCALE = 1e7;
    /**
     * 합칠 때 좌표를 맞추는 격자. 적는 자릿수와 같다.
     * 한 필지의 변 중간에 이웃 필지의 꼭짓점이 놓이면 그 꼭짓점은 반올림 때문에 변에서 조금 벗어나 있다.
     * 격자 한 칸 안의 어긋남을 같은 자리로 보고 합쳐야 두 필지가 한 조각이 된다.
     */
    private static final PrecisionModel GRID = new PrecisionModel(COORDINATE_SCALE);

    private ParcelUnion() {
    }

    /**
     * @param geoJsons 필지 경계들. {@link #write} 가 적은 MultiPolygon
     * @return 합친 도형. 쓸 수 있는 도형이 하나도 없으면 null
     */
    static Geometry merge(List<String> geoJsons) {
        List<Geometry> polygons = new ArrayList<>();
        for (String geoJson : geoJsons) {
            polygons.addAll(parse(geoJson));
        }
        return polygons.isEmpty() ? null : UnaryUnionNG.union(polygons, GRID);
    }

    /**
     * 도형을 GeoJSON MultiPolygon 으로 적는다. 좌표는 소수 7자리로 반올림한다.
     *
     * @return 다각형이 하나도 없으면 null
     */
    static String write(Geometry geometry) {
        StringBuilder out = new StringBuilder("{\"type\":\"MultiPolygon\",\"coordinates\":[");
        int written = 0;
        for (int i = 0; i < geometry.getNumGeometries(); i++) {
            if (!(geometry.getGeometryN(i) instanceof Polygon polygon) || polygon.isEmpty()) {
                continue;
            }
            out.append(written++ == 0 ? "[" : ",[");
            ring(out, polygon.getExteriorRing().getCoordinates());
            for (int hole = 0; hole < polygon.getNumInteriorRing(); hole++) {
                out.append(',');
                ring(out, polygon.getInteriorRingN(hole).getCoordinates());
            }
            out.append(']');
        }
        return written == 0 ? null : out.append("]}").toString();
    }

    /** GeoJSON MultiPolygon 을 다각형들로 읽는다. 읽지 못한 조각은 버린다. */
    private static List<Geometry> parse(String geoJson) {
        List<Geometry> polygons = new ArrayList<>();
        JsonNode root;
        try {
            root = JSON.readTree(geoJson);
        } catch (RuntimeException e) {
            return polygons;
        }
        for (JsonNode polygon : root.path("coordinates")) {
            addPolygon(polygons, polygon);
        }
        return polygons;
    }

    private static void addPolygon(List<Geometry> polygons, JsonNode rings) {
        LinearRing shell = null;
        List<LinearRing> holes = new ArrayList<>();
        for (JsonNode ringNode : rings) {
            List<Coordinate> coordinates = new ArrayList<>();
            for (JsonNode point : ringNode) {
                coordinates.add(new Coordinate(point.path(0).asDouble(), point.path(1).asDouble()));
            }
            if (coordinates.size() < 3) {
                continue;
            }
            if (!coordinates.getFirst().equals2D(coordinates.getLast())) {
                coordinates.add(coordinates.getFirst().copy());
            }
            if (coordinates.size() < 4) {
                continue;
            }
            LinearRing ring = FACTORY.createLinearRing(coordinates.toArray(Coordinate[]::new));
            if (shell == null) {
                shell = ring;
            } else {
                holes.add(ring);
            }
        }
        if (shell == null) {
            return;
        }
        Geometry fixed = GeometryFixer.fix(FACTORY.createPolygon(shell, holes.toArray(LinearRing[]::new)));
        for (int i = 0; i < fixed.getNumGeometries(); i++) {
            if (fixed.getGeometryN(i) instanceof Polygon polygon && !polygon.isEmpty()) {
                polygons.add(polygon);
            }
        }
    }

    private static void ring(StringBuilder out, Coordinate[] coordinates) {
        out.append('[');
        for (int i = 0; i < coordinates.length; i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append('[').append(Math.round(coordinates[i].x * COORDINATE_SCALE) / COORDINATE_SCALE)
                    .append(',').append(Math.round(coordinates[i].y * COORDINATE_SCALE) / COORDINATE_SCALE).append(']');
        }
        out.append(']');
    }
}

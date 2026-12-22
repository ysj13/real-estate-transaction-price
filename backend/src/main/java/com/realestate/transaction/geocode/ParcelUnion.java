package com.realestate.transaction.geocode;

import java.util.ArrayList;
import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.util.GeometryFixer;
import org.locationtech.jts.operation.overlayng.OverlayNGRobust;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 필지 경계 여러 개를 하나의 도형으로 합친다. 맞닿은 필지 사이의 선이 사라져 단지 바깥 테두리만 남는다.
 * 입력과 출력은 GeoJSON MultiPolygon 문자열(경도·위도 순서)이다.
 */
final class ParcelUnion {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final GeometryFactory FACTORY = new GeometryFactory();
    /** 위도 1도의 길이(m) */
    private static final double METERS_PER_DEGREE = 111_320;

    private ParcelUnion() {
    }

    /**
     * @param geoJsons 필지 경계들. Polygon 이나 MultiPolygon
     * @return 합친 MultiPolygon. 쓸 수 있는 도형이 하나도 없으면 null
     */
    static String union(List<String> geoJsons) {
        List<Geometry> polygons = new ArrayList<>();
        for (String geoJson : geoJsons) {
            polygons.addAll(parse(geoJson));
        }
        if (polygons.isEmpty()) {
            return null;
        }
        Geometry merged = OverlayNGRobust.union(FACTORY.buildGeometry(polygons));
        StringBuilder out = new StringBuilder("{\"type\":\"MultiPolygon\",\"coordinates\":[");
        int written = 0;
        for (int i = 0; i < merged.getNumGeometries(); i++) {
            if (!(merged.getGeometryN(i) instanceof Polygon polygon) || polygon.isEmpty()) {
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

    /**
     * 도형이 한 점에서 얼마나 떨어져 있는지. 도형의 바깥 테두리 꼭짓점 평균 위치까지의 거리(m)다.
     * 엉뚱한 곳의 필지를 걸러 내는 데만 쓰므로 어림값이면 된다. 도형을 읽지 못하면 무한대.
     */
    static double distanceMeters(String geoJson, double latitude, double longitude) {
        double sumX = 0;
        double sumY = 0;
        int count = 0;
        for (Geometry polygon : parse(geoJson)) {
            for (Coordinate c : ((Polygon) polygon).getExteriorRing().getCoordinates()) {
                sumX += c.x;
                sumY += c.y;
                count++;
            }
        }
        if (count == 0) {
            return Double.POSITIVE_INFINITY;
        }
        double dy = (sumY / count - latitude) * METERS_PER_DEGREE;
        double dx = (sumX / count - longitude) * METERS_PER_DEGREE * Math.cos(Math.toRadians(latitude));
        return Math.hypot(dx, dy);
    }

    /** GeoJSON 을 다각형들로 읽는다. 읽지 못한 조각은 버린다. */
    private static List<Geometry> parse(String geoJson) {
        List<Geometry> polygons = new ArrayList<>();
        JsonNode root;
        try {
            root = JSON.readTree(geoJson);
        } catch (RuntimeException e) {
            return polygons;
        }
        JsonNode coordinates = root.path("coordinates");
        String type = root.path("type").asString("");
        if (type.equals("Polygon")) {
            addPolygon(polygons, coordinates);
        } else if (type.equals("MultiPolygon")) {
            for (JsonNode polygon : coordinates) {
                addPolygon(polygons, polygon);
            }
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
            out.append('[').append(coordinates[i].x).append(',').append(coordinates[i].y).append(']');
        }
        out.append(']');
    }
}

package com.realestate.transaction.building;

/**
 * 연속지적도의 좌표계 EPSG:5186 (중부원점, GRS80 타원체의 횡메르카토르 도법)의 미터 좌표를 경위도로 바꾼다.
 * GRS80 의 경위도는 WGS84 와 1m 안쪽으로 같아서 그대로 지도 좌표로 쓴다.
 * 계산은 횡메르카토르 역변환의 표준 급수식이다 (Snyder, Map Projections: A Working Manual 의 횡메르카토르 장).
 */
final class Epsg5186 {

    /** 타원체의 긴반지름 (m) */
    private static final double SEMI_MAJOR_AXIS = 6_378_137.0;
    /** 타원체의 편평률 */
    private static final double FLATTENING = 1 / 298.257222101;
    /** 중앙 자오선 경도와 원점 위도 (도) */
    private static final double CENTRAL_MERIDIAN = 127.0;
    private static final double ORIGIN_LATITUDE = 38.0;
    /** 원점의 동쪽·북쪽 좌표에 더해 둔 값 (m). 축척 계수는 1 이다 */
    private static final double FALSE_EASTING = 200_000.0;
    private static final double FALSE_NORTHING = 600_000.0;

    /** 이심률의 제곱 */
    private static final double E2 = FLATTENING * (2 - FLATTENING);
    /** 제2이심률의 제곱 */
    private static final double EP2 = E2 / (1 - E2);

    private static final double MERIDIAN_COEFFICIENT = 1 - E2 / 4 - 3 * E2 * E2 / 64 - 5 * E2 * E2 * E2 / 256;
    private static final double ORIGIN_MERIDIAN_DISTANCE = meridianDistance(Math.toRadians(ORIGIN_LATITUDE));

    private Epsg5186() {
    }

    /**
     * @param x 동쪽 좌표 (m)
     * @param y 북쪽 좌표 (m)
     * @return 경도, 위도 (도)
     */
    static double[] toLongitudeLatitude(double x, double y) {
        // 그 북쪽 좌표만큼 자오선을 따라 올라간 곳의 위도(발자국 위도)를 먼저 구한다
        double mu = (ORIGIN_MERIDIAN_DISTANCE + (y - FALSE_NORTHING)) / (SEMI_MAJOR_AXIS * MERIDIAN_COEFFICIENT);
        double e1 = (1 - Math.sqrt(1 - E2)) / (1 + Math.sqrt(1 - E2));
        double e1Squared = e1 * e1;
        double footpoint = mu
                + (3 * e1 / 2 - 27 * e1 * e1Squared / 32) * Math.sin(2 * mu)
                + (21 * e1Squared / 16 - 55 * e1Squared * e1Squared / 32) * Math.sin(4 * mu)
                + (151 * e1 * e1Squared / 96) * Math.sin(6 * mu)
                + (1097 * e1Squared * e1Squared / 512) * Math.sin(8 * mu);

        // 거기서 동쪽으로 벗어난 만큼 위도와 경도를 고친다
        double sin = Math.sin(footpoint);
        double cos = Math.cos(footpoint);
        double tan = sin / cos;
        double c = EP2 * cos * cos;
        double t = tan * tan;
        double curvature = 1 - E2 * sin * sin;
        double n = SEMI_MAJOR_AXIS / Math.sqrt(curvature);
        double r = SEMI_MAJOR_AXIS * (1 - E2) / (curvature * Math.sqrt(curvature));
        double d = (x - FALSE_EASTING) / n;
        double d2 = d * d;

        double latitude = footpoint - (n * tan / r) * (d2 / 2
                - (5 + 3 * t + 10 * c - 4 * c * c - 9 * EP2) * d2 * d2 / 24
                + (61 + 90 * t + 298 * c + 45 * t * t - 252 * EP2 - 3 * c * c) * d2 * d2 * d2 / 720);
        double longitude = (d
                - (1 + 2 * t + c) * d * d2 / 6
                + (5 - 2 * c + 28 * t - 3 * c * c + 8 * EP2 + 24 * t * t) * d * d2 * d2 / 120) / cos;
        return new double[] {CENTRAL_MERIDIAN + Math.toDegrees(longitude), Math.toDegrees(latitude)};
    }

    /** 적도에서 그 위도까지 자오선을 따라 잰 거리 (m). */
    private static double meridianDistance(double latitude) {
        return SEMI_MAJOR_AXIS * (MERIDIAN_COEFFICIENT * latitude
                - (3 * E2 / 8 + 3 * E2 * E2 / 32 + 45 * E2 * E2 * E2 / 1024) * Math.sin(2 * latitude)
                + (15 * E2 * E2 / 256 + 45 * E2 * E2 * E2 / 1024) * Math.sin(4 * latitude)
                - (35 * E2 * E2 * E2 / 3072) * Math.sin(6 * latitude));
    }
}

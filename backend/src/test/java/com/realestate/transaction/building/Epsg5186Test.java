package com.realestate.transaction.building;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class Epsg5186Test {

    private static final double SEMI_MAJOR_AXIS = 6_378_137.0;
    private static final double FLATTENING = 1 / 298.257222101;
    private static final double E2 = FLATTENING * (2 - FLATTENING);
    private static final double EP2 = E2 / (1 - E2);

    @Test
    void 원점은_경도_127도_위도_38도다() {
        double[] longitudeLatitude = Epsg5186.toLongitudeLatitude(200_000, 600_000);

        assertThat(longitudeLatitude[0]).isCloseTo(127.0, within(1e-9));
        assertThat(longitudeLatitude[1]).isCloseTo(38.0, within(1e-9));
    }

    @Test
    void 서울_종로구_청운동_1번지의_꼭짓점을_경위도로_바꾼다() {
        // 연속지적도 서울 파일에서 필지 1111010100100010000 의 꼭짓점 하나
        double[] longitudeLatitude = Epsg5186.toLongitudeLatitude(197_117.8858, 554_729.2364);

        assertThat(longitudeLatitude[0]).isCloseTo(126.9673661, within(1e-7));
        assertThat(longitudeLatitude[1]).isCloseTo(37.5921237, within(1e-7));
    }

    @Test
    void 경위도로_바꾼_것을_다시_미터로_바꾸면_1mm_안에서_원래_값이다() {
        // 원점, 서울, 인천 옹진군 백령도 쪽 서쪽 끝, 경기 동쪽 끝, 남쪽 끝, 북쪽 끝
        double[][] points = {
                {200_000, 600_000}, {197_117.8858, 554_729.2364}, {-10_000, 595_000},
                {285_000, 530_000}, {215_000, 480_000}, {190_000, 640_000}};

        for (double[] point : points) {
            double[] longitudeLatitude = Epsg5186.toLongitudeLatitude(point[0], point[1]);
            double[] meters = toMeters(longitudeLatitude[0], longitudeLatitude[1]);

            assertThat(meters[0]).isCloseTo(point[0], within(0.001));
            assertThat(meters[1]).isCloseTo(point[1], within(0.001));
        }
    }

    /** 같은 타원체와 원점으로 경위도를 미터로 바꾸는 횡메르카토르 정변환의 표준 급수식. */
    private static double[] toMeters(double longitude, double latitude) {
        double phi = Math.toRadians(latitude);
        double sin = Math.sin(phi);
        double cos = Math.cos(phi);
        double t = Math.tan(phi) * Math.tan(phi);
        double c = EP2 * cos * cos;
        double n = SEMI_MAJOR_AXIS / Math.sqrt(1 - E2 * sin * sin);
        double a = Math.toRadians(longitude - 127.0) * cos;
        double x = 200_000 + n * (a
                + (1 - t + c) * Math.pow(a, 3) / 6
                + (5 - 18 * t + t * t + 72 * c - 58 * EP2) * Math.pow(a, 5) / 120);
        double y = 600_000 + meridianDistance(phi) - meridianDistance(Math.toRadians(38.0))
                + n * Math.tan(phi) * (a * a / 2
                + (5 - t + 9 * c + 4 * c * c) * Math.pow(a, 4) / 24
                + (61 - 58 * t + t * t + 600 * c - 330 * EP2) * Math.pow(a, 6) / 720);
        return new double[] {x, y};
    }

    private static double meridianDistance(double phi) {
        return SEMI_MAJOR_AXIS * ((1 - E2 / 4 - 3 * E2 * E2 / 64 - 5 * E2 * E2 * E2 / 256) * phi
                - (3 * E2 / 8 + 3 * E2 * E2 / 32 + 45 * E2 * E2 * E2 / 1024) * Math.sin(2 * phi)
                + (15 * E2 * E2 / 256 + 45 * E2 * E2 * E2 / 1024) * Math.sin(4 * phi)
                - (35 * E2 * E2 * E2 / 3072) * Math.sin(6 * phi));
    }
}

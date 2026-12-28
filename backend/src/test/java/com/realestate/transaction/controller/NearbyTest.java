package com.realestate.transaction.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.realestate.transaction.dto.NearbyResponse;
import com.realestate.transaction.exception.BuildingNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 건물 주변의 지하철역 조회. 역이 없는 바다 위(위도 37.05, 경도 125.05)에 건물과 역을 만들어 넣고 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class NearbyTest {

    @Autowired
    BuildingController buildingController;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void 직선거리_1km_안의_역을_가까운_순으로_주고_환승역은_노선마다_한_줄이다() {
        long building = insertBuilding("37.05", "125.05");
        // 위도 0.001 도는 약 111m 다
        insertStation("먼역", "9호선", "37.0580", "125.05");
        insertStation("환승역", "2호선", "37.0530", "125.05");
        insertStation("환승역", "신분당선", "37.0520", "125.05");
        insertStation("가까운역", "1호선", "37.0510", "125.05");
        // 이름과 노선이 같은 줄이 또 있으면 가까운 하나만 준다
        insertStation("가까운역", "1호선", "37.0515", "125.05");
        // 1km 를 넘는 역과 좌표가 없는 역은 빠진다
        insertStation("너무먼역", "3호선", "37.0600", "125.05");
        insertStation("좌표없는역", "4호선", null, null);

        NearbyResponse nearby = buildingController.getNearby(building);

        assertThat(nearby.subwayStations()).extracting(NearbyResponse.SubwayStation::name)
                .containsExactly("가까운역", "환승역", "환승역", "먼역");
        assertThat(nearby.subwayStations()).extracting(NearbyResponse.SubwayStation::lineName)
                .containsExactly("1호선", "신분당선", "2호선", "9호선");
        assertThat(nearby.subwayStations().get(0).distanceMeters()).isBetween(110, 112);
        assertThat(nearby.subwayStations().get(1).distanceMeters()).isBetween(221, 224);
        assertThat(nearby.subwayStations().get(2).distanceMeters()).isBetween(332, 335);
        assertThat(nearby.subwayStations().get(3).distanceMeters()).isBetween(888, 891);
    }

    @Test
    void 동서_방향의_거리는_위도만큼_줄어든_경도_길이로_잰다() {
        long building = insertBuilding("37.05", "125.05");
        // 위도 37.05 도에서 경도 0.01 도는 약 887m 다 (적도에서는 1,112m)
        insertStation("동쪽역", "1호선", "37.05", "125.06");

        assertThat(buildingController.getNearby(building).subwayStations()).singleElement()
                .satisfies(station -> assertThat(station.distanceMeters()).isBetween(885, 890));
    }

    @Test
    void 가까운_역이_없거나_건물에_좌표가_없으면_빈_목록이다() {
        insertStation("가까운역", "1호선", "37.0510", "125.05");

        assertThat(buildingController.getNearby(insertBuilding("37.2", "125.3")).subwayStations()).isEmpty();
        assertThat(buildingController.getNearby(insertBuilding(null, null)).subwayStations()).isEmpty();
    }

    @Test
    void 없는_건물이면_BuildingNotFoundException() {
        assertThatThrownBy(() -> buildingController.getNearby(-1L)).isInstanceOf(BuildingNotFoundException.class);
    }

    private long insertBuilding(String latitude, String longitude) {
        return jdbcTemplate.queryForObject("""
                insert into building (housing_type, pnu, name, title_name, road_address_name, sigungu_code, legal_dong_code, legal_dong_name, jibun, latitude, longitude)
                values ('APT', '00000000001' || lpad(cast(nextval('building_id_seq') as text), 8, '0'), '테스트아파트', '테스트아파트', '테스트아파트', '00000', '00000', '테스트동', '1',
                        cast(? as numeric), cast(? as numeric))
                returning id
                """, Long.class, latitude, longitude);
    }

    private void insertStation(String name, String lineName, String latitude, String longitude) {
        jdbcTemplate.update("""
                insert into subway_station (station_name, line_name, latitude, longitude)
                values (?, ?, cast(? as numeric), cast(? as numeric))
                """, name, lineName, latitude, longitude);
    }
}

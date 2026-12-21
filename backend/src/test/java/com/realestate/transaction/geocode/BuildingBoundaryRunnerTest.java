package com.realestate.transaction.geocode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.realestate.transaction.geocode.BuildingBoundaryRunner.Target;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** 호출은 가짜로 바꾸고 저장은 개발 DB 에 한다. 테스트가 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class BuildingBoundaryRunnerTest {

    private static final String PNU = "0000000000100010002";
    private static final String GEOMETRY =
            "{\"type\":\"MultiPolygon\",\"coordinates\":[[[[127.01,37.51],[127.02,37.51],[127.02,37.52],[127.01,37.51]]]]}";

    @Autowired
    private BuildingBoundaryRunner boundaryRunner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private VworldParcelClient parcelClient;

    private long buildingId;

    @BeforeEach
    void 좌표만_있는_테스트용_건물을_만든다() {
        buildingId = jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, sigungu_code, legal_dong_code, legal_dong_name, jibun, road_address)
                values ('APT', '테스트', '00000', '00000', '테스트동', '1-2', '테스트로 3')
                returning id
                """, Long.class);
        jdbcTemplate.update(
                "insert into building_map (building_id, latitude, longitude, source) values (?, 37.5, 127.0, 'VWORLD_PARCEL')",
                buildingId);
    }

    @Test
    void 필지를_찾으면_경계와_출처를_넣는다() {
        given(parcelClient.fetchBoundary(PNU)).willReturn(Optional.of(GEOMETRY));

        boolean found = boundaryRunner.collect(new Target(buildingId, PNU));

        assertThat(found).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "select boundary ->> 'type' from building_map where building_id = ?", String.class, buildingId))
                .isEqualTo("MultiPolygon");
        assertThat(jdbcTemplate.queryForObject(
                "select boundary_source from building_map where building_id = ?", String.class, buildingId))
                .isEqualTo("VWORLD_PARCEL");
    }

    @Test
    void 필지를_못_찾으면_그대로_둔다() {
        given(parcelClient.fetchBoundary(PNU)).willReturn(Optional.empty());

        boolean found = boundaryRunner.collect(new Target(buildingId, PNU));

        assertThat(found).isFalse();
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from building_map where building_id = ? and boundary is null", Integer.class, buildingId))
                .isEqualTo(1);
    }
}

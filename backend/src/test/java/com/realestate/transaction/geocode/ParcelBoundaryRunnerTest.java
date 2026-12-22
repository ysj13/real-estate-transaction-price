package com.realestate.transaction.geocode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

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
class ParcelBoundaryRunnerTest {

    private static final String MAIN = "0000000000100010002";
    private static final String NEXT = "0000000000100010003";
    private static final String GONE = "0000000000100010004";
    private static final String FAR = "0000000000100010005";

    @Autowired
    private ParcelBoundaryRunner parcelRunner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private VworldParcelClient parcelClient;

    private long buildingId;

    @BeforeEach
    void 대표_지번_경계만_있는_테스트용_단지를_만든다() {
        // 다른 단지의 필지를 부르지 않도록, 이 테스트 안에서만 모두 찾아본 것으로 해 둔다
        jdbcTemplate.update("update building_parcel set checked = true");
        buildingId = jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, sigungu_code, legal_dong_code, legal_dong_name, jibun, road_address)
                values ('APT', '테스트', '00000', '00000', '테스트동', '1-2', '테스트로 3')
                returning id
                """, Long.class);
        jdbcTemplate.update("insert into building_address (building_id, pnu, is_main) values (?, ?, true)", buildingId, MAIN);
        jdbcTemplate.update("""
                insert into building_map (building_id, latitude, longitude, source, boundary, boundary_source)
                values (?, 37.0005, 127.0005, 'VWORLD', cast(? as jsonb), 'VWORLD_PARCEL')
                """, buildingId, ParcelUnionTest.square(127.0, 37.0));
        for (String pnu : new String[] {MAIN, NEXT, GONE, FAR}) {
            jdbcTemplate.update("insert into building_parcel (building_id, pnu) values (?, ?)", buildingId, pnu);
        }
    }

    @Test
    void 부속지번_필지를_받아_단지_경계를_합친다() {
        given(parcelClient.fetchBoundary(NEXT)).willReturn(Optional.of(ParcelUnionTest.square(127.001, 37.0)));
        given(parcelClient.fetchBoundary(GONE)).willReturn(Optional.empty());
        // 약 4km 떨어진 필지
        given(parcelClient.fetchBoundary(FAR)).willReturn(Optional.of(ParcelUnionTest.square(127.05, 37.0)));

        parcelRunner.run();

        ParcelBoundaryRunner.Progress progress = parcelRunner.progress();
        assertThat(progress.total()).isEqualTo(3);
        assertThat(progress.found()).isEqualTo(2);
        assertThat(progress.notFound()).isEqualTo(1);
        assertThat(progress.merged()).isGreaterThanOrEqualTo(1);
        assertThat(progress.stopReason()).isEqualTo("끝까지 처리함");
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from building_parcel where building_id = ? and checked", Integer.class, buildingId))
                .isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject(
                "select boundary_source from building_map where building_id = ?", String.class, buildingId))
                .isEqualTo("VWORLD_PARCELS");
        // 맞닿은 두 필지는 하나로 합쳐지고, 먼 필지는 빠진다
        assertThat(jdbcTemplate.queryForObject(
                "select jsonb_array_length(boundary -> 'coordinates') from building_map where building_id = ?",
                Integer.class, buildingId)).isEqualTo(1);
    }

    @Test
    void 경계가_있는_필지가_하나뿐이면_단지_경계를_그대로_둔다() {
        given(parcelClient.fetchBoundary(NEXT)).willReturn(Optional.empty());
        given(parcelClient.fetchBoundary(GONE)).willReturn(Optional.empty());
        given(parcelClient.fetchBoundary(FAR)).willReturn(Optional.empty());

        parcelRunner.run();

        assertThat(jdbcTemplate.queryForObject(
                "select boundary_source from building_map where building_id = ?", String.class, buildingId))
                .isEqualTo("VWORLD_PARCEL");
    }
}

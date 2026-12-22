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
                insert into building_map (building_id, latitude, longitude, source)
                values (?, 37.0005, 127.0005, 'VWORLD')
                """, buildingId);
        // 대표 지번 필지는 받아 둔 것으로 하고, 부속지번 필지 세 개는 아직 찾아보지 않았다
        jdbcTemplate.update("insert into building_parcel (building_id, pnu, boundary, checked) values (?, ?, cast(? as jsonb), true)",
                buildingId, MAIN, ParcelUnionTest.square(127.0, 37.0));
        for (String pnu : new String[] {NEXT, GONE, FAR}) {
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
        // 맞닿은 두 필지는 하나로 합쳐지고, 먼 필지는 빠진다
        assertThat(jdbcTemplate.queryForObject(
                "select jsonb_array_length(boundary -> 'coordinates') from building_map where building_id = ?",
                Integer.class, buildingId)).isEqualTo(1);
    }

    @Test
    void 경계가_있는_필지가_하나뿐이면_대표_지번_필지가_단지_경계다() {
        given(parcelClient.fetchBoundary(NEXT)).willReturn(Optional.empty());
        given(parcelClient.fetchBoundary(GONE)).willReturn(Optional.empty());
        given(parcelClient.fetchBoundary(FAR)).willReturn(Optional.empty());

        parcelRunner.run();

        assertThat(jdbcTemplate.queryForObject("""
                select m.boundary = p.boundary from building_map m join building_parcel p on p.building_id = m.building_id
                where m.building_id = ? and p.pnu = ?
                """, Boolean.class, buildingId, MAIN)).isTrue();
    }

    @Test
    void 대표_지번_필지가_없는_단지는_필지를_넣고_받아_단지_경계로_쓴다() {
        long other = jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, sigungu_code, legal_dong_code, legal_dong_name)
                values ('APT', '새단지', '00000', '00000', '테스트동') returning id
                """, Long.class);
        jdbcTemplate.update("insert into building_address (building_id, pnu, is_main) values (?, '0000000000100010009', true)", other);
        jdbcTemplate.update("insert into building_map (building_id, latitude, longitude, source) values (?, 37.0005, 127.0005, 'VWORLD')", other);
        given(parcelClient.fetchBoundary(org.mockito.ArgumentMatchers.anyString())).willReturn(Optional.empty());
        given(parcelClient.fetchBoundary("0000000000100010009")).willReturn(Optional.of(ParcelUnionTest.square(127.0, 37.0)));

        parcelRunner.run();

        assertThat(jdbcTemplate.queryForObject(
                "select boundary is not null from building_map where building_id = ?", Boolean.class, other)).isTrue();
    }
}

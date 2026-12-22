package com.realestate.transaction.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 개발 DB 에 테스트용 건물과 출처별 값을 넣어 다시 계산해 본다. 테스트가 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class BuildingInfoResolverTest {

    @Autowired
    private BuildingInfoResolver resolver;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void 대장_값을_먼저_쓰고_없는_항목만_KAPT로_채운다() {
        long id = building();
        register(id, 300, false, 4, null);
        areaType(id, 310);
        kapt(id, 999, 9, 400);

        resolver.resolve();

        assertThat(row(id)).containsEntry("household_count", 300).containsEntry("household_count_source", "REGISTER")
                .containsEntry("dong_count", 4).containsEntry("dong_count_source", "REGISTER")
                .containsEntry("parking_count", 400).containsEntry("parking_count_source", "KAPT")
                .containsEntry("approved_date", Date.valueOf(LocalDate.of(2010, 3, 2)))
                .containsEntry("approved_date_source", "REGISTER");
        assertThat(row(id).get("floor_area_ratio").toString()).isEqualTo("249.90");
    }

    @Test
    void 세대수는_대장_평형합_동별나눔_KAPT_순서로_고른다() {
        long areaOnly = building();
        areaType(areaOnly, 120);
        kapt(areaOnly, 999, 1, 100);
        long split = building();
        register(split, 220, true, null, null);
        kapt(split, 999, 1, 100);
        long kaptOnly = building();
        kapt(kaptOnly, 500, 5, 600);
        long nothing = building();
        jdbcTemplate.update("update building set household_count = 77, household_count_source = 'KAPT' where id = ?", nothing);

        resolver.resolve();

        assertThat(row(areaOnly)).containsEntry("household_count", 120).containsEntry("household_count_source", "AREA_TYPE");
        assertThat(row(split)).containsEntry("household_count", 220).containsEntry("household_count_source", "REGISTER_DONG");
        assertThat(row(kaptOnly)).containsEntry("household_count", 500).containsEntry("household_count_source", "KAPT")
                .containsEntry("dong_count", 5).containsEntry("approved_date_source", "KAPT");
        // 어느 출처에도 없는 값은 비운다
        assertThat(row(nothing)).containsEntry("household_count", null).containsEntry("household_count_source", null);
    }

    @Test
    void 믿을_수_없는_값은_쓰지_않는다() {
        // 대장 세대수가 평형별 세대수 합의 3분의 1에도 못 미치면 합을 쓴다
        long wrongRegister = building();
        register(wrongRegister, 2, false, 1, 500);
        areaType(wrongRegister, 441);
        // 차이가 그보다 작으면 대장 값을 둔다
        long closeEnough = building();
        register(closeEnough, 200, false, 1, 1001);
        areaType(closeEnough, 441);
        kapt(closeEnough, 200, 1, 5000);

        resolver.resolve();

        assertThat(row(wrongRegister)).containsEntry("household_count", 441).containsEntry("household_count_source", "AREA_TYPE")
                .containsEntry("parking_count", 500).containsEntry("parking_count_source", "REGISTER");
        // 세대당 5대를 넘는 주차대수는 대장 것도 K-apt 것도 쓰지 않는다
        assertThat(row(closeEnough)).containsEntry("household_count", 200).containsEntry("household_count_source", "REGISTER")
                .containsEntry("parking_count", null).containsEntry("parking_count_source", null);
    }

    @Test
    void 다시_돌리면_바뀌는_것이_없다() {
        long id = building();
        kapt(id, 500, 5, 600);
        resolver.resolve();

        assertThat(resolver.resolve()).isZero();
    }

    private long building() {
        return jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, sigungu_code, legal_dong_code, legal_dong_name)
                values ('APT', '테스트', '00000', '00000', '테스트동')
                returning id
                """, Long.class);
    }

    private void register(long id, int households, boolean splitByDong, Integer dongs, Integer parking) {
        jdbcTemplate.update("""
                insert into building_register (building_id, household_count, is_split_by_dong, dong_count, parking_count,
                                               approved_date, floor_area_ratio, building_coverage_ratio)
                values (?, ?, ?, ?, ?, date '2010-03-02', 249.9, 20.5)
                """, id, households, splitByDong, dongs, parking);
    }

    private void areaType(long id, int households) {
        jdbcTemplate.update(
                "insert into building_area_type (building_id, exclusive_area, household_count) values (?, 84.9, ?)", id, households);
    }

    private void kapt(long id, int households, int dongs, int parking) {
        jdbcTemplate.update("""
                insert into kapt_complex (kapt_code, name, legal_dong_code, household_count, dong_count, parking_count,
                                          approved_date, building_id)
                values (?, '테스트', '0000000000', ?, ?, ?, date '2020-01-02', ?)
                """, "T" + id, households, dongs, parking, id);
    }

    private Map<String, Object> row(long id) {
        return jdbcTemplate.queryForMap("select * from building where id = ?", id);
    }
}

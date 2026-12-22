package com.realestate.transaction.register;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 개발 DB 에 테스트용 단지를 넣어 맞춰 본다. 테스트가 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class HouseholdReconcilerTest {

    @Autowired
    private HouseholdReconciler householdReconciler;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void 세대수를_평형별_세대수_합과_맞춘다() {
        long empty = building(null, 300, 100, 60);
        long tiny = building(2, 1000, 100, 60);
        long close = building(100, null, 100, 60);
        long noTypes = building(null, 50);

        householdReconciler.reconcile();

        assertThat(row(empty)).containsEntry("household_count", 160).containsEntry("parking_count", 300)
                .containsEntry("household_count_source", "AREA_TYPE");
        // 2세대 → 160세대, 세대당 5대를 넘는 주차대수는 비운다
        assertThat(row(tiny)).containsEntry("household_count", 160).containsEntry("parking_count", null);
        // 1.6배 차이는 그대로 둔다
        assertThat(row(close)).containsEntry("household_count", 100).containsEntry("household_count_source", null);
        assertThat(row(noTypes)).containsEntry("household_count", null).containsEntry("parking_count", 50);
    }

    private long building(Integer households, Integer parking, int... typeHouseholds) {
        long id = jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, sigungu_code, legal_dong_code, legal_dong_name, jibun, road_address,
                                      household_count, parking_count)
                values ('APT', '테스트', '00000', '00000', '테스트동', '1-2', '테스트로 3', ?, ?)
                returning id
                """, Long.class, households, parking);
        for (int i = 0; i < typeHouseholds.length; i++) {
            jdbcTemplate.update("insert into building_area_type (building_id, exclusive_area, household_count) values (?, ?, ?)",
                    id, 59 + i * 25, typeHouseholds[i]);
        }
        return id;
    }

    private Map<String, Object> row(long id) {
        return jdbcTemplate.queryForMap("select household_count, household_count_source, parking_count from building where id = ?", id);
    }
}

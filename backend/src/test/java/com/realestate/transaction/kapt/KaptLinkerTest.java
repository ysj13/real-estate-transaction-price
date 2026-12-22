package com.realestate.transaction.kapt;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 개발 DB 에 테스트용 건물과 K-apt 단지를 넣어 연결해 본다. 테스트가 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class KaptLinkerTest {

    private static final String DONG = "0000000000";

    @Autowired
    private KaptLinker linker;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void 주소가_같은_건물과_연결하고_빈_항목만_채운다() {
        long empty = building("빈단지", "10-1", "테스트로 1", null, null);
        long filled = building("대장있는단지", "20", "테스트로 2", 300, "REGISTER");
        long byRoad = building("도로명단지", "30", "테스트로 3", null, null);
        kapt("T0000001", "10-1", "서울특별시 테스트구 다른로 9", 500, 5, 600);
        kapt("T0000002", "20", "서울특별시 테스트구 테스트로 2", 999, 9, 900);
        kapt("T0000003", "99", "서울특별시 테스트구 테스트로 3", 120, 2, 5000);

        linker.link();

        assertThat(row(empty)).containsEntry("kapt_code", "T0000001")
                .containsEntry("household_count", 500).containsEntry("household_count_source", "KAPT")
                .containsEntry("dong_count", 5).containsEntry("dong_count_source", "KAPT")
                .containsEntry("parking_count", 600).containsEntry("parking_count_source", "KAPT")
                .containsEntry("approved_date", Date.valueOf(LocalDate.of(2020, 1, 2)))
                .containsEntry("approved_date_source", "KAPT");
        // 대장으로 채운 세대수는 그대로 두고, 비어 있던 동수만 채운다
        assertThat(row(filled)).containsEntry("kapt_code", "T0000002")
                .containsEntry("household_count", 300).containsEntry("household_count_source", "REGISTER")
                .containsEntry("dong_count", 9);
        // 지번이 달라도 도로명 주소가 같으면 연결한다. 세대당 5대를 넘는 주차대수는 넣지 않는다
        assertThat(row(byRoad)).containsEntry("kapt_code", "T0000003")
                .containsEntry("household_count", 120).containsEntry("parking_count", null);
    }

    @Test
    void 건물이나_단지가_둘_이상_걸리면_연결하지_않는다() {
        long first = building("한필지단지1", "40", "테스트로 4", null, null);
        long second = building("한필지단지2", "40", "테스트로 4", null, null);
        long split = building("나뉜단지", "50", "테스트로 5", null, null);
        kapt("T0000004", "40", "서울특별시 테스트구 테스트로 4", 700, 7, 700);
        kapt("T0000005", "50", "서울특별시 테스트구 테스트로 5", 200, 2, 200);
        kapt("T0000006", "50", "서울특별시 테스트구 테스트로 5", 100, 1, 100);

        KaptLinker.Result result = linker.link();

        assertThat(result.ambiguous()).isGreaterThanOrEqualTo(3);
        for (long id : new long[] {first, second, split}) {
            assertThat(row(id)).containsEntry("kapt_code", null).containsEntry("household_count", null);
        }
    }

    @Test
    void 파일_값을_먼저_쓰고_KAPT로_채웠던_값은_따라_바꾼다() {
        long fromApi = building("API로채운단지", "60", "테스트로 6", 400, "KAPT");
        long fromRegister = building("대장단지", "70", "테스트로 7", 400, "REGISTER");
        long fileOnly = building("파일만있는단지", "80", "테스트로 8", null, null);
        kapt("T0000007", "60", "서울특별시 테스트구 테스트로 6", 400, 4, 400);
        kapt("T0000008", "70", "서울특별시 테스트구 테스트로 7", 400, 4, 400);
        jdbcTemplate.update("""
                insert into kapt_complex (kapt_code, name, legal_dong_code, jibun, road_address)
                values ('T0000009', '테스트', ?, '80', '서울특별시 테스트구 테스트로 8')
                """, DONG);
        jdbcTemplate.update("""
                update kapt_complex set file_household_count = 450, file_dong_count = 6, file_parking_count = 500,
                                        file_approved_date = date '2021-03-04'
                where kapt_code in ('T0000007', 'T0000008', 'T0000009')
                """);

        linker.link();

        assertThat(row(fromApi)).containsEntry("household_count", 450).containsEntry("household_count_source", "KAPT")
                .containsEntry("dong_count", 6).containsEntry("parking_count", 500)
                .containsEntry("approved_date", Date.valueOf(LocalDate.of(2021, 3, 4)));
        assertThat(row(fromRegister)).containsEntry("household_count", 400)
                .containsEntry("household_count_source", "REGISTER");
        // 기본정보 API 를 부르지 않은 단지도 파일로 주소가 있으면 연결한다
        assertThat(row(fileOnly)).containsEntry("kapt_code", "T0000009").containsEntry("household_count", 450);
    }

    @Test
    void 도로명_주소는_끝이_같아야_같다고_본다() {
        assertThat(KaptLinker.sameAddress(null, "서울특별시 강남구 개포로 310", "1", "개포로 310")).isTrue();
        assertThat(KaptLinker.sameAddress(null, "서울특별시 강남구 개포로 310", "1", "개포로 31")).isFalse();
        assertThat(KaptLinker.sameAddress(null, "서울특별시 강남구 남개포로 310", "1", "개포로 310")).isFalse();
        assertThat(KaptLinker.sameAddress("660-4", null, "660-4", null)).isTrue();
        assertThat(KaptLinker.sameAddress(null, null, null, null)).isFalse();
    }

    private long building(String name, String jibun, String road, Integer households, String source) {
        return jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, sigungu_code, legal_dong_code, legal_dong_name, jibun, road_address,
                                      household_count, household_count_source)
                values ('APT', ?, '00000', '00000', '테스트동', ?, ?, ?, ?)
                returning id
                """, Long.class, name, jibun, road, households, source);
    }

    /** K-apt 세대수(household_count)는 호수의 두 배로 넣어, 건물에는 호수가 들어가는지 본다. */
    private void kapt(String code, String jibun, String road, int households, int dongs, int parking) {
        jdbcTemplate.update("""
                insert into kapt_complex (kapt_code, name, legal_dong_code, jibun, road_address, household_count, ho_count,
                                          dong_count, approved_date, parking_count, basis, basis_checked, detail_checked)
                values (?, '테스트', ?, ?, ?, ?, ?, ?, date '2020-01-02', ?, '{}', true, true)
                """, code, DONG, jibun, road, households * 2, households, dongs, parking);
    }

    private Map<String, Object> row(long id) {
        return jdbcTemplate.queryForMap("""
                select kapt_code, household_count, household_count_source, dong_count, dong_count_source,
                       parking_count, parking_count_source, approved_date, approved_date_source
                from building where id = ?
                """, id);
    }
}

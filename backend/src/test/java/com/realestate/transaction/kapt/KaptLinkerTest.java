package com.realestate.transaction.kapt;

import static org.assertj.core.api.Assertions.assertThat;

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
    void 주소가_같은_건물과_연결하고_건물_기본정보를_다시_계산한다() {
        long byJibun = building("지번단지", "10-1", "테스트로 1");
        long byRoad = building("도로명단지", "30", "테스트로 3");
        kapt("T0000001", "10-1", "서울특별시 테스트구 다른로 9", 500);
        kapt("T0000003", "99", "서울특별시 테스트구 테스트로 3", 120);

        linker.link();

        assertThat(linkedCode(byJibun)).isEqualTo("T0000001");
        // 지번이 달라도 도로명 주소가 같으면 연결한다
        assertThat(linkedCode(byRoad)).isEqualTo("T0000003");
        assertThat(jdbcTemplate.queryForMap("select household_count, household_count_source from building where id = ?", byJibun))
                .containsEntry("household_count", 500).containsEntry("household_count_source", "KAPT");
    }

    @Test
    void 건물이나_단지가_둘_이상_걸리면_연결하지_않는다() {
        long first = building("한필지단지1", "40", "테스트로 4");
        long second = building("한필지단지2", "40", "테스트로 4");
        long split = building("나뉜단지", "50", "테스트로 5");
        kapt("T0000004", "40", "서울특별시 테스트구 테스트로 4", 700);
        kapt("T0000005", "50", "서울특별시 테스트구 테스트로 5", 200);
        kapt("T0000006", "50", "서울특별시 테스트구 테스트로 5", 100);

        KaptLinker.Result result = linker.link();

        assertThat(result.ambiguous()).isGreaterThanOrEqualTo(3);
        for (long id : new long[] {first, second, split}) {
            assertThat(linkedCode(id)).isNull();
        }
    }

    @Test
    void 도로명_주소는_끝이_같아야_같다고_본다() {
        assertThat(KaptLinker.sameAddress(null, "서울특별시 강남구 개포로 310", "1", "개포로 310")).isTrue();
        assertThat(KaptLinker.sameAddress(null, "서울특별시 강남구 개포로 310", "1", "개포로 31")).isFalse();
        assertThat(KaptLinker.sameAddress(null, "서울특별시 강남구 남개포로 310", "1", "개포로 310")).isFalse();
        assertThat(KaptLinker.sameAddress("660-4", null, "660-4", null)).isTrue();
        assertThat(KaptLinker.sameAddress(null, null, null, null)).isFalse();
    }

    private long building(String name, String jibun, String road) {
        return jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, sigungu_code, legal_dong_code, legal_dong_name, jibun, road_address)
                values ('APT', ?, '00000', '00000', '테스트동', ?, ?)
                returning id
                """, Long.class, name, jibun, road);
    }

    private void kapt(String code, String jibun, String road, int households) {
        jdbcTemplate.update("""
                insert into kapt_complex (kapt_code, name, legal_dong_code, jibun, road_address, household_count)
                values (?, '테스트', ?, ?, ?, ?)
                """, code, DONG, jibun, road, households);
    }

    private String linkedCode(long buildingId) {
        return jdbcTemplate.query("select kapt_code from kapt_complex where building_id = ?",
                rs -> rs.next() ? rs.getString(1) : null, buildingId);
    }
}

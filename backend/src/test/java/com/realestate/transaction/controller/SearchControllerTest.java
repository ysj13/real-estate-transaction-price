package com.realestate.transaction.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.dto.SearchResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * 검색.
 * 앞쪽 테스트는 적재된 수도권 자료를 그대로 읽는다. 건물명은 대장에 적힌 이름이라 실거래 단지명과 다를 수 있어서
 * 특정 이름 하나에 기대지 않고 결과 전체의 성질을 본다.
 * 뒤쪽 테스트는 없는 시군구 00000 에 건물을 만들어 넣고 끝나면 되돌린다.
 */
@SpringBootTest
@Transactional
class SearchControllerTest {

    private static final String SIGUNGU = "00000";

    @Autowired
    SearchController searchController;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void 건물을_이름으로_찾고_검색어로_시작하는_이름이_먼저_온다() {
        SearchResponse response = searchController.search("은마", Set.of(HousingType.APT), null, null);

        assertThat(response.buildings()).isNotEmpty().hasSizeLessThanOrEqualTo(10);
        assertThat(response.buildings()).allSatisfy(building ->
                assertThat(building.name().replace(" ", "")).contains("은마"));
        assertThat(response.buildings().getFirst().name()).startsWith("은마");
    }

    @Test
    void 띄어_쓴_검색어로도_붙여_쓴_이름을_찾는다() {
        SearchResponse response = searchController.search("헬리오 시티", Set.of(HousingType.APT), null, null);

        assertThat(response.buildings()).isNotEmpty();
        assertThat(response.buildings()).allSatisfy(building ->
                assertThat(building.name().replace(" ", "")).contains("헬리오시티"));
    }

    @Test
    void 지역을_이름으로_찾는다() {
        SearchResponse response = searchController.search("강남", Set.of(HousingType.APT), null, null);

        assertThat(response.regions()).isNotEmpty().hasSizeLessThanOrEqualTo(5);
        SearchResponse.Region first = response.regions().getFirst();
        assertThat(first.unit()).isEqualTo(RegionUnit.SIGUNGU);
        assertThat(first.code()).isEqualTo("11680");
        assertThat(first.name()).isEqualTo("강남구");
        assertThat(first.parentName()).isEqualTo("서울특별시");

        assertThat(searchController.search("대치동", Set.of(HousingType.APT), null, null).regions())
                .anySatisfy(region -> {
                    assertThat(region.unit()).isEqualTo(RegionUnit.DONG);
                    assertThat(region.parentName()).isEqualTo("서울특별시 강남구");
                });
    }

    @Test
    void 빈_검색어와_특수_문자는_빈_결과다() {
        assertThat(searchController.search("  ", Set.of(HousingType.APT), null, null).buildings()).isEmpty();
        assertThat(searchController.search("%", Set.of(HousingType.APT), null, null).buildings()).isEmpty();
        assertThat(searchController.search("_", Set.of(HousingType.APT), null, null).regions()).isEmpty();
    }

    @Test
    void 너무_긴_검색어는_400() {
        assertThatThrownBy(() -> searchController.search("가".repeat(51), Set.of(HousingType.APT), null, null))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void 이름의_띄어쓰기와_대소문자를_무시하고_큰_건물이_먼저_온다() {
        jdbcTemplate.update("insert into collection_target (sigungu_code, name) values (?, '테스트도 테스트구')", SIGUNGU);
        long small = insertBuilding("APT", "0000000000100010000", "검색시험 Sky 아파트", "검색시험일동", 100, true);
        long large = insertBuilding("APT", "0000000000100020000", "검색시험SKY타운", "검색시험일동", 900, true);
        long notPrefixed = insertBuilding("APT", "0000000000100030000", "새검색시험sky", "검색시험일동", 5000, true);

        SearchResponse response = searchController.search("검색시험 sky", Set.of(HousingType.APT), null, null);

        // 검색어로 시작하는 이름이 먼저, 그 안에서는 세대수가 많은 건물이 먼저다
        assertThat(response.buildings()).extracting(SearchResponse.Building::id).containsExactly(large, small, notPrefixed);
        assertThat(response.buildings().getFirst()).satisfies(building -> {
            assertThat(building.name()).isEqualTo("검색시험SKY타운");
            assertThat(building.regionName()).isEqualTo("테스트도 테스트구");
            assertThat(building.legalDongName()).isEqualTo("검색시험일동");
        });
    }

    @Test
    void 대장_이름이_없는_건물은_실거래_단지명으로_찾고_대장_이름이_있으면_실거래_단지명으로는_찾지_않는다() {
        long unnamed = insertBuilding("ROW", "0000000000100010000", null, "검색시험일동", 10, true);
        long named = insertBuilding("ROW", "0000000000100020000", "대장에적힌이름", "검색시험일동", 10, true);
        jdbcTemplate.update("update building set trade_name = '검색시험실거래빌라' where id in (?, ?)", unnamed, named);

        SearchResponse response = searchController.search("검색시험실거래", Set.of(HousingType.ROW), null, null);

        assertThat(response.buildings()).extracting(SearchResponse.Building::id).containsExactly(unnamed);
        assertThat(response.buildings().getFirst().name()).isEqualTo("검색시험실거래빌라");
    }

    @Test
    void 띄어_쓴_뒤_낱말이_검색어로_시작하는_지역은_검색어로_시작하는_것으로_본다() {
        jdbcTemplate.update(
                "insert into collection_target (sigungu_code, name) values (?, '테스트도 검색시험시 검색둘째구')", SIGUNGU);
        insertBuilding("APT", "0000000000100010000", "검색시험아파트", "검색둘째동", 100, true);

        SearchResponse response = searchController.search("검색둘째", Set.of(HousingType.APT), null, null);

        // "검색시험시 검색둘째구" 도 검색어로 시작하는 것으로 쳐서, 검색어로 시작하는 법정동보다 시군구가 먼저 온다
        assertThat(response.regions()).extracting(SearchResponse.Region::name)
                .containsExactly("검색시험시 검색둘째구", "검색둘째동");
        assertThat(response.regions().getFirst()).satisfies(region -> {
            assertThat(region.unit()).isEqualTo(RegionUnit.SIGUNGU);
            assertThat(region.code()).isEqualTo(SIGUNGU);
            assertThat(region.parentName()).isEqualTo("테스트도");
        });
    }

    @Test
    void 요청한_주거_형태의_좌표가_있는_건물과_그_건물이_있는_지역만_찾는다() {
        jdbcTemplate.update("insert into collection_target (sigungu_code, name) values (?, '테스트도 테스트구')", SIGUNGU);
        long officetel = insertBuilding("OFFI", "0000000000100010000", "검색시험오피스텔", "검색시험일동", 50, true);
        insertBuilding("OFFI", "0000000000100020000", "검색시험좌표없음", "검색시험이동", 50, false);
        insertBuilding("OFFI", "0000000000100030000", null, "검색시험일동", 50, true);

        SearchResponse officetels = searchController.search("검색시험", Set.of(HousingType.OFFI), null, null);
        assertThat(officetels.buildings()).extracting(SearchResponse.Building::id).containsExactly(officetel);
        assertThat(officetels.regions()).singleElement().satisfies(region -> {
            assertThat(region.unit()).isEqualTo(RegionUnit.DONG);
            assertThat(region.code()).isEqualTo("0000000001");
            assertThat(region.name()).isEqualTo("검색시험일동");
            assertThat(region.parentName()).isEqualTo("테스트도 테스트구");
            assertThat(region.latitude()).isEqualByComparingTo("37.05");
            assertThat(region.longitude()).isEqualByComparingTo("125.05");
        });

        SearchResponse apartments = searchController.search("검색시험", Set.of(HousingType.APT), null, null);
        assertThat(apartments.buildings()).isEmpty();
        assertThat(apartments.regions()).isEmpty();
    }

    @Test
    void 건물은_두_글자부터_찾고_지역은_한_글자로도_찾는다() {
        jdbcTemplate.update("insert into collection_target (sigungu_code, name) values (?, '테스트도 테스트구')", SIGUNGU);
        long building = insertBuilding("OFFI", "0000000000100010000", "쀍쀍타워", "쀍동", 50, true);

        SearchResponse oneLetter = searchController.search("쀍", Set.of(HousingType.OFFI), null, null);
        assertThat(oneLetter.buildings()).isEmpty();
        assertThat(oneLetter.regions()).extracting(SearchResponse.Region::name).containsExactly("쀍동");

        SearchResponse twoLetters = searchController.search("쀍쀍", Set.of(HousingType.OFFI), null, null);
        assertThat(twoLetters.buildings()).extracting(SearchResponse.Building::id).containsExactly(building);
    }

    @Test
    void 두_글자_조각을_다_가졌어도_검색어가_이어져_있지_않은_이름은_찾지_않는다() {
        // 이름의 조각은 {검색, 색다, 다라, 라가, 가나, 나다} 라서 "가나다라"의 조각 {가나, 나다, 다라} 를 모두 가졌지만 그 순서로 이어져 있지 않다
        insertBuilding("OFFI", "0000000000100010000", "검색다라 가나다", "검색시험일동", 50, true);

        assertThat(searchController.search("가나다라", Set.of(HousingType.OFFI), null, null).buildings()).isEmpty();
        assertThat(searchController.search("다라가나", Set.of(HousingType.OFFI), null, null).buildings()).hasSize(1);
    }

    @Test
    void 건물_이름의_특수_문자는_글자_그대로_찾는다() {
        long percent = insertBuilding("OFFI", "0000000000100010000", "검색시험100%타워", "검색시험일동", 50, true);
        long underscore = insertBuilding("OFFI", "0000000000100020000", "검색시험_A타워", "검색시험일동", 50, true);
        insertBuilding("OFFI", "0000000000100030000", "검색시험보통타워", "검색시험일동", 50, true);

        assertThat(searchController.search("0%", Set.of(HousingType.OFFI), null, null).buildings())
                .extracting(SearchResponse.Building::id).containsExactly(percent);
        assertThat(searchController.search("_a", Set.of(HousingType.OFFI), null, null).buildings())
                .extracting(SearchResponse.Building::id).containsExactly(underscore);
        assertThat(searchController.search("%%", Set.of(HousingType.OFFI), null, null).buildings()).isEmpty();
        assertThat(searchController.search("__", Set.of(HousingType.OFFI), null, null).buildings()).isEmpty();
        assertThat(searchController.search("\\\\", Set.of(HousingType.OFFI), null, null).buildings()).isEmpty();
    }

    @Test
    void 지도_중심을_주면_검색어로_시작하는_이름_안에서_가까운_건물과_지역이_먼저_온다() {
        jdbcTemplate.update("insert into collection_target (sigungu_code, name) values (?, '테스트도 테스트구')", SIGUNGU);
        long farLarge = insertBuilding("OFFI", "0000000000100010000", "검색시험큰타워", "검색시험일동", 9000, "37.05", "125.05");
        long nearSmall = insertBuilding("OFFI", "0000000000100020000", "검색시험작은타워", "검색시험이동", 10, "37.90", "125.90");
        long nearNotPrefixed = insertBuilding("OFFI", "0000000000100030000", "새검색시험타워", "검색시험이동", 10, "37.90", "125.90");

        SearchResponse withoutCenter = searchController.search("검색시험", Set.of(HousingType.OFFI), null, null);
        assertThat(withoutCenter.buildings()).extracting(SearchResponse.Building::id).containsExactly(farLarge, nearSmall, nearNotPrefixed);
        assertThat(withoutCenter.regions()).extracting(SearchResponse.Region::name).containsExactly("검색시험이동", "검색시험일동");

        SearchResponse nearSecond = searchController.search("검색시험", Set.of(HousingType.OFFI), 37.9, 125.9);
        assertThat(nearSecond.buildings()).extracting(SearchResponse.Building::id).containsExactly(nearSmall, farLarge, nearNotPrefixed);
        assertThat(nearSecond.regions()).extracting(SearchResponse.Region::name).containsExactly("검색시험이동", "검색시험일동");

        SearchResponse nearFirst = searchController.search("검색시험", Set.of(HousingType.OFFI), 37.05, 125.05);
        assertThat(nearFirst.buildings()).extracting(SearchResponse.Building::id).containsExactly(farLarge, nearSmall, nearNotPrefixed);
        assertThat(nearFirst.regions()).extracting(SearchResponse.Region::name).containsExactly("검색시험일동", "검색시험이동");
    }

    @Test
    void 지도_중심이_하나만_있거나_범위를_벗어나면_400() {
        assertThatThrownBy(() -> searchController.search("은마", Set.of(HousingType.APT), 37.5, null))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> searchController.search("은마", Set.of(HousingType.APT), 137.5, 127.0))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> searchController.search("은마", Set.of(HousingType.APT), Double.NaN, 127.0))
                .isInstanceOf(ResponseStatusException.class);
    }

    /**
     * 시군구 00000 에 건물 한 줄을 넣고 건물 번호를 돌려준다.
     * 법정동 코드는 이름이 '검색시험일동' 이면 00001, 아니면 00002 로 둔다. hasCoordinates 가 false 면 좌표를 비운다.
     */
    private long insertBuilding(String housingType, String pnu, String name, String legalDongName, int householdCount,
                                boolean hasCoordinates) {
        return insertBuilding(housingType, pnu, name, legalDongName, householdCount,
                hasCoordinates ? "37.05" : null, hasCoordinates ? "125.05" : null);
    }

    /** 좌표를 정해서 넣는다. */
    private long insertBuilding(String housingType, String pnu, String name, String legalDongName, int householdCount,
                                String latitude, String longitude) {
        return jdbcTemplate.queryForObject("""
                insert into building (housing_type, pnu, name, sigungu_code, legal_dong_code, legal_dong_name, jibun,
                                      latitude, longitude, household_count)
                values (?, ?, ?, ?, ?, ?, '1', cast(? as numeric), cast(? as numeric), ?)
                returning id
                """, Long.class, housingType, pnu, name, SIGUNGU, legalDongName.equals("검색시험일동") ? "00001" : "00002",
                legalDongName, latitude, longitude, householdCount);
    }
}

package com.realestate.transaction.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.dto.SearchResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;

/** 검색. 적재된 수도권 데이터를 그대로 읽는다. */
@SpringBootTest
class SearchControllerTest {

    @Autowired
    SearchController searchController;

    @Test
    void 단지를_이름으로_찾고_검색어로_시작하는_이름이_먼저_온다() {
        SearchResponse response = searchController.search("은마");

        assertThat(response.buildings()).isNotEmpty().hasSizeLessThanOrEqualTo(10);
        assertThat(response.buildings()).allSatisfy(building -> {
            assertThat(building.name().replace(" ", "")).contains("은마");
            assertThat(building.latitude()).isNotNull();
            assertThat(building.longitude()).isNotNull();
        });
        assertThat(response.buildings().getFirst().name()).startsWith("은마");
    }

    @Test
    void 띄어쓰기와_대소문자를_무시한다() {
        assertThat(searchController.search("래미안 대치 팰리스").buildings())
                .extracting(SearchResponse.Building::name).anyMatch(name -> name.contains("래미안대치팰리스"));
        assertThat(searchController.search("skview").buildings()).isNotEmpty();
    }

    @Test
    void 지역을_이름으로_찾는다() {
        SearchResponse response = searchController.search("강남");

        assertThat(response.regions()).isNotEmpty().hasSizeLessThanOrEqualTo(5);
        SearchResponse.Region first = response.regions().getFirst();
        assertThat(first.unit()).isEqualTo(RegionUnit.SIGUNGU);
        assertThat(first.code()).isEqualTo("11680");
        assertThat(first.name()).isEqualTo("강남구");
        assertThat(first.parentName()).isEqualTo("서울특별시");

        assertThat(searchController.search("분당").regions().getFirst().name()).isEqualTo("성남시 분당구");

        assertThat(searchController.search("대치동").regions())
                .anySatisfy(region -> {
                    assertThat(region.unit()).isEqualTo(RegionUnit.DONG);
                    assertThat(region.parentName()).isEqualTo("서울특별시 강남구");
                });
    }

    @Test
    void 빈_검색어와_특수_문자는_빈_결과다() {
        assertThat(searchController.search("  ").buildings()).isEmpty();
        assertThat(searchController.search("%").buildings()).isEmpty();
        assertThat(searchController.search("_").regions()).isEmpty();
    }

    @Test
    void 너무_긴_검색어는_400() {
        assertThatThrownBy(() -> searchController.search("가".repeat(51))).isInstanceOf(ResponseStatusException.class);
    }
}

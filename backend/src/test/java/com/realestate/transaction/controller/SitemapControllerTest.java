package com.realestate.transaction.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** 검색 엔진에 알리는 주소 목록. 없는 시군구 00000 에 건물을 만들어 넣고 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class SitemapControllerTest {

    @Autowired
    SitemapController sitemapController;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void 건물_주소_목록은_좌표가_있는_건물만_번호_순으로_담고_목록들의_목록이_마지막_쪽까지_가리킨다() {
        long located = insertBuilding("0000000000100010000", "37.05", "125.05");
        long unlocated = insertBuilding("0000000000100020000", null, null);
        // 방금 넣은 건물은 번호가 가장 커서 마지막 쪽에 있다
        long buildingCount = jdbcTemplate.queryForObject("select count(*) from building where latitude is not null", Long.class);
        int lastPage = (int) Math.ceilDiv(buildingCount, 50_000);

        String index = sitemapController.getIndex();
        String last = sitemapController.getBuildingPage(lastPage);

        assertThat(index).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<sitemapindex xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">");
        assertThat(index).contains("<loc>https://silgeoraeview.com/sitemaps/site.xml</loc>");
        assertThat(index).contains("<loc>https://silgeoraeview.com/sitemaps/buildings-" + lastPage + ".xml</loc>");
        assertThat(index).doesNotContain("buildings-" + (lastPage + 1) + ".xml");
        assertThat(last).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">");
        assertThat(last).endsWith("<url><loc>https://silgeoraeview.com/buildings/" + located + "</loc></url>\n</urlset>\n");
        assertThat(last).doesNotContain("/buildings/" + unlocated + "<");
        assertThat(last.lines().filter(line -> line.startsWith("<url>")).count()).isEqualTo(buildingCount - (lastPage - 1) * 50_000L);
    }

    @Test
    void 건물_수를_넘는_쪽은_빈_목록이고_쪽_번호가_1_보다_작으면_잘못된_요청이다() {
        assertThat(sitemapController.getBuildingPage(100_000)).doesNotContain("<url>").endsWith("</urlset>\n");
        assertThatThrownBy(() -> sitemapController.getBuildingPage(0)).isInstanceOf(ResponseStatusException.class);
    }

    private long insertBuilding(String pnu, String latitude, String longitude) {
        return jdbcTemplate.queryForObject("""
                insert into building (housing_type, pnu, sigungu_code, legal_dong_code, legal_dong_name, latitude, longitude)
                values ('APT', ?, '00000', '00000', '테스트동', cast(? as numeric), cast(? as numeric))
                returning id
                """, Long.class, pnu, latitude, longitude);
    }
}

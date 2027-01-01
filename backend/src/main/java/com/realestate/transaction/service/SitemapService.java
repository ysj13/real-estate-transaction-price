package com.realestate.transaction.service;

import com.realestate.transaction.repository.BuildingRepository;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 검색 엔진에 알리는 주소 목록(sitemap)을 만든다. 좌표가 있는 건물의 화면 주소(/buildings/번호)를 건물 번호 순으로 5만 개씩 나눈다.
 * 이유: 건물 화면으로 가는 링크가 다른 페이지에 없어, 목록으로 알리지 않으면 검색 엔진이 건물 주소를 찾지 못한다.
 * 좌표가 없는 건물은 지도에 놓을 수 없어 넣지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, timeoutString = "${query.timeout-seconds}")
public class SitemapService {

    /** 목록 하나에 넣는 주소 수. 규약의 상한(5만 개)이다 */
    static final int PAGE_SIZE = 50_000;

    private static final String XML_HEADER = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n";
    private static final String NAMESPACE = "http://www.sitemaps.org/schemas/sitemap/0.9";

    private final BuildingRepository buildingRepository;

    /** 사이트 주소. 목록에 적는 주소의 앞부분이다 */
    @Value("${site.origin}")
    private String siteOrigin;

    /** 목록들의 목록. 첫 화면 주소가 든 파일(/sitemaps/site.xml)과 건물 주소 목록들을 적는다. */
    public String findIndex() {
        int pageCount = (int) Math.ceilDiv(buildingRepository.countByLatitudeIsNotNull(), PAGE_SIZE);
        String buildingSitemaps = IntStream.rangeClosed(1, pageCount)
                .mapToObj(page -> "  <sitemap><loc>%s/sitemaps/buildings-%d.xml</loc></sitemap>\n".formatted(siteOrigin, page))
                .collect(Collectors.joining());
        return XML_HEADER + "<sitemapindex xmlns=\"" + NAMESPACE + "\">\n"
                + "  <sitemap><loc>" + siteOrigin + "/sitemaps/site.xml</loc></sitemap>\n"
                + buildingSitemaps + "</sitemapindex>\n";
    }

    /**
     * 건물 주소 목록 하나. 없는 쪽이면 주소가 없는 빈 목록이다.
     *
     * @param page 1 부터 세는 쪽 번호
     */
    public String findBuildingPage(int page) {
        List<Long> buildingIds = buildingRepository.findIdsWithCoordinates(PAGE_SIZE, (long) (page - 1) * PAGE_SIZE);
        String urls = buildingIds.stream()
                .map(id -> "<url><loc>" + siteOrigin + "/buildings/" + id + "</loc></url>\n")
                .collect(Collectors.joining());
        return XML_HEADER + "<urlset xmlns=\"" + NAMESPACE + "\">\n" + urls + "</urlset>\n";
    }
}

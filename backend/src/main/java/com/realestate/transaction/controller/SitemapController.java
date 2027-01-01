package com.realestate.transaction.controller;

import com.realestate.transaction.service.SitemapService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 검색 엔진에 알리는 주소 목록(sitemap). 화면이 부르지 않고, 웹 서버(nginx)가 /sitemap.xml 과 /sitemaps/buildings-번호.xml 로 온 요청을 넘긴다
 * (deploy/nginx/locations.conf).
 */
@RestController
@RequestMapping("/api/sitemaps")
@RequiredArgsConstructor
public class SitemapController {

    private static final String XML = "application/xml;charset=UTF-8";

    private final SitemapService sitemapService;

    /** 목록들의 목록. */
    @GetMapping(value = "/index", produces = XML)
    public String getIndex() {
        return sitemapService.findIndex();
    }

    /** 건물 주소 목록 하나 (5만 개까지). page 는 1 부터 세고, 1 보다 작으면 400. 건물 수를 넘는 쪽은 빈 목록이다. */
    @GetMapping(value = "/buildings/{page}", produces = XML)
    public String getBuildingPage(@PathVariable int page) {
        if (page < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "쪽 번호는 1 부터입니다");
        }
        return sitemapService.findBuildingPage(page);
    }
}

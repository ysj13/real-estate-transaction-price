package com.realestate.transaction.controller;

import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.SearchResponse;
import com.realestate.transaction.service.SearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
public class SearchController {

    private static final int MAX_QUERY_LENGTH = 50;

    private final SearchService searchService;

    /**
     * housingType 의 건물과 그 건물이 있는 지역(시군구, 법정동)을 이름으로 찾는다. 지역은 5개, 건물은 10개까지 돌려준다.
     * 검색어가 비어 있으면 빈 결과, 50자를 넘거나 없는 주거 형태면 400.
     */
    @GetMapping
    public SearchResponse search(@RequestParam("q") String query,
                                 @RequestParam(defaultValue = "APT") HousingType housingType) {
        if (query.length() > MAX_QUERY_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "검색어가 너무 깁니다");
        }
        return searchService.search(query, housingType);
    }
}

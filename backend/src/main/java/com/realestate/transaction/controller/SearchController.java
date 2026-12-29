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

import java.util.Set;

@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
public class SearchController {

    private static final int MAX_QUERY_LENGTH = 50;

    private final SearchService searchService;

    /**
     * housingTypes(쉼표로 이어 여러 개) 의 건물과 그 건물이 있는 지역(시군구, 법정동)을 이름으로 찾는다. 지역은 5개까지 돌려준다.
     * 건물은 이름이 맞는 건물, 찾은 지역 안의 건물, 이름이 맞는 첫 건물 가까이의 건물 순서로 이은 목록에서
     * buildingOffset 개를 건너뛴 다음 5개를 돌려준다 (더 보기).
     * 지도 중심(centerLat, centerLng)을 같이 주면 이름이 검색어로 시작하는 것 안에서 가까운 것을 먼저 돌려준다 (정렬 규칙은 SearchService).
     * 검색어가 비어 있으면 빈 결과, 50자를 넘거나 DB 가 받지 못하는 글자(코드 0)가 있거나 없는 주거 형태거나 중심 좌표가 하나만 있거나 범위를 벗어나거나
     * buildingOffset 이 0 ~ 25 밖이면 400.
     */
    @GetMapping
    public SearchResponse search(@RequestParam("q") String query,
                                 @RequestParam(defaultValue = "APT") Set<HousingType> housingTypes,
                                 @RequestParam(required = false) Double centerLat,
                                 @RequestParam(required = false) Double centerLng,
                                 @RequestParam(defaultValue = "0") int buildingOffset) {
        if (query.length() > MAX_QUERY_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "검색어가 너무 깁니다");
        }
        if (query.indexOf('\0') >= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "검색어에 쓸 수 없는 글자가 있습니다");
        }
        if (buildingOffset < 0 || buildingOffset > SearchService.MAX_BUILDING_OFFSET) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "건너뛸 건물 수가 올바르지 않습니다");
        }
        return searchService.search(query, housingTypes, center(centerLat, centerLng), buildingOffset);
    }

    /** 지도 중심. 둘 다 없으면 null. */
    private static SearchService.Center center(Double latitude, Double longitude) {
        if (latitude == null && longitude == null) {
            return null;
        }
        if (latitude == null || longitude == null || !(Math.abs(latitude) <= 90) || !(Math.abs(longitude) <= 180)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "지도 중심 좌표가 올바르지 않습니다");
        }
        return new SearchService.Center(latitude, longitude);
    }
}

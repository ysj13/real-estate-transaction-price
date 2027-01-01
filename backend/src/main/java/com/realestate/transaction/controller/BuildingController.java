package com.realestate.transaction.controller;

import com.realestate.transaction.dto.BuildingDetailResponse;
import com.realestate.transaction.dto.BuildingPageText;
import com.realestate.transaction.dto.NearbyResponse;
import com.realestate.transaction.dto.RentResponse;
import com.realestate.transaction.dto.SaleResponse;
import com.realestate.transaction.exception.BuildingNotFoundException;
import com.realestate.transaction.service.BuildingService;
import com.realestate.transaction.service.NearbyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/buildings")
@RequiredArgsConstructor
public class BuildingController {

    private final BuildingService buildingService;
    private final NearbyService nearbyService;

    @GetMapping("/{id}")
    public BuildingDetailResponse getBuildingDetail(@PathVariable Long id) {
        return buildingService.findBuildingDetail(id);
    }

    /**
     * 건물 화면의 HTML head 에 넣는 줄들 (제목, 설명, 대표 주소, 공유 미리보기용 글).
     * 화면이 부르지 않고, 웹 서버(nginx)가 /buildings/번호 로 온 요청에 답할 때 index.html 에 끼워 넣는다 (deploy/nginx/locations.conf).
     * 없는 건물이면 404 가 아니라 검색 결과에 올리지 말라는 줄을 준다.
     * 이유: 번호 자리에 아무 숫자나 넣어도 화면이 떠서, 없는 건물의 주소가 빈 페이지로 검색에 올라갈 수 있다.
     * 404 로 답하면 웹 서버가 백엔드가 잠깐 답하지 못한 경우와 같이 다뤄, 그때는 있는 건물까지 검색에서 빠진다.
     */
    @GetMapping(value = "/{id}/page-head", produces = "text/html;charset=UTF-8")
    public String getPageHead(@PathVariable Long id) {
        try {
            return buildingService.findPageText(id).toHeadHtml();
        } catch (BuildingNotFoundException e) {
            return BuildingPageText.MISSING_BUILDING_HEAD_HTML;
        }
    }

    /** 건물의 매매 거래 전부. 계약일 최신순. */
    @GetMapping("/{id}/sales")
    public List<SaleResponse> getSales(@PathVariable Long id) {
        return buildingService.findSales(id);
    }

    /** 건물의 전세·월세 거래 전부. 계약일 최신순. */
    @GetMapping("/{id}/rents")
    public List<RentResponse> getRents(@PathVariable Long id) {
        return buildingService.findRents(id);
    }

    /** 건물 주변 정보. 지금은 직선거리 1km 안의 지하철역만 있다. */
    @GetMapping("/{id}/nearby")
    public NearbyResponse getNearby(@PathVariable Long id) {
        return nearbyService.findNearby(id);
    }
}

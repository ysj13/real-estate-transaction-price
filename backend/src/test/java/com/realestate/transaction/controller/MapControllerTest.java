package com.realestate.transaction.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.realestate.transaction.dto.MapMarkerResponse;
import com.realestate.transaction.dto.RegionSummaryResponse;
import com.realestate.transaction.dto.RegionUnit;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 지도 마커 범위 조회. 적재된 수도권 데이터를 그대로 읽는다. */
@SpringBootTest
class MapControllerTest {

    @Autowired
    MapController mapController;

    private static BigDecimal number(String value) {
        return new BigDecimal(value);
    }

    @Test
    void 범위_안의_단지만_돌려준다() {
        BigDecimal south = number("37.49");
        BigDecimal west = number("127.02");
        BigDecimal north = number("37.51");
        BigDecimal east = number("127.04");

        List<MapMarkerResponse> markers = mapController.getMarkers(south, west, north, east);

        assertThat(markers).isNotEmpty();
        assertThat(markers).allSatisfy(marker -> {
            assertThat(marker.latitude()).isBetween(south, north);
            assertThat(marker.longitude()).isBetween(west, east);
            assertThat(marker.name()).isNotBlank();
        });
        assertThat(markers).extracting(MapMarkerResponse::id).doesNotHaveDuplicates();
        assertThat(markers).anySatisfy(marker -> assertThat(marker.latestDealAmount()).isNotNull());
    }

    @Test
    void 건물이_없는_범위는_빈_목록이다() {
        List<MapMarkerResponse> markers = mapController.getMarkers(number("37.0"), number("125.0"), number("37.1"), number("125.1"));

        assertThat(markers).isEmpty();
    }

    @Test
    void 꼭짓점이_뒤바뀌면_400() {
        assertThatThrownBy(() -> mapController.getMarkers(number("37.51"), number("127.02"), number("37.49"), number("127.04")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> mapController.getMarkers(number("37.49"), number("127.04"), number("37.51"), number("127.02")))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void 범위가_너무_넓으면_400() {
        assertThatThrownBy(() -> mapController.getMarkers(number("37.0"), number("127.0"), number("37.31"), number("127.1")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> mapController.getMarkers(number("37.0"), number("127.0"), number("37.1"), number("127.31")))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void 지역_요약은_단위가_커질수록_지역_수가_줄고_단지_수_합은_같다() {
        List<RegionSummaryResponse> sidos = mapController.getRegionSummaries(RegionUnit.SIDO);
        List<RegionSummaryResponse> sigungus = mapController.getRegionSummaries(RegionUnit.SIGUNGU);
        List<RegionSummaryResponse> dongs = mapController.getRegionSummaries(RegionUnit.DONG);

        assertThat(sidos).isNotEmpty();
        assertThat(sigungus).hasSizeGreaterThan(sidos.size());
        assertThat(dongs).hasSizeGreaterThan(sigungus.size());
        long total = sidos.stream().mapToLong(RegionSummaryResponse::buildingCount).sum();
        assertThat(sigungus.stream().mapToLong(RegionSummaryResponse::buildingCount).sum()).isEqualTo(total);
        assertThat(dongs.stream().mapToLong(RegionSummaryResponse::buildingCount).sum()).isEqualTo(total);
        assertThat(sigungus).extracting(RegionSummaryResponse::code).doesNotHaveDuplicates();
        assertThat(dongs).extracting(RegionSummaryResponse::code).doesNotHaveDuplicates();
        assertThat(sigungus).allSatisfy(region -> {
            assertThat(region.name()).isNotBlank();
            assertThat(region.latitude()).isBetween(number("33"), number("39"));
            assertThat(region.longitude()).isBetween(number("124"), number("132"));
        });
        assertThat(sigungus).anySatisfy(region -> assertThat(region.averageAmount()).isPositive());
        // 가격이 있으면 어느 평형대의 가격인지도 함께 온다
        assertThat(sigungus).allSatisfy(region ->
                assertThat(region.representativeArea() == null).isEqualTo(region.averageAmount() == null));
    }
}

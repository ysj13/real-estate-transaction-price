package com.realestate.transaction.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.realestate.transaction.CollectedData;
import com.realestate.transaction.domain.DealKind;
import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.MapMarkerResponse;
import com.realestate.transaction.dto.RegionSummaryResponse;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.exception.BuildingNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * 지도 마커·지역 요약·경계 조회.
 * 앞쪽 테스트는 적재된 수도권 자료를 그대로 읽는다. 뒤쪽 테스트는 없는 시군구 00000 에 건물을 만들어 넣고 끝나면 되돌린다.
 * 만든 건물은 실제 건물이 없는 서해 위(위도 37.0~37.1, 경도 125.0~125.1)에 둔다.
 */
@SpringBootTest
@Transactional
class MapControllerTest {

    private static final String SIGUNGU = "00000";
    private static final double SEA_SOUTH = 37.0;
    private static final double SEA_WEST = 125.0;
    private static final double SEA_NORTH = 37.1;
    private static final double SEA_EAST = 125.1;
    private static final String BOUNDARY =
            "{\"type\":\"MultiPolygon\",\"coordinates\":[[[[125.05,37.05],[125.06,37.05],[125.06,37.06],[125.05,37.05]]]]}";

    @Autowired
    MapController mapController;

    @Autowired
    JdbcTemplate jdbcTemplate;

    private static BigDecimal number(String value) {
        return new BigDecimal(value);
    }

    @Test
    void 범위_안의_건물만_돌려준다() {
        CollectedData.assumeLoaded(jdbcTemplate);
        BigDecimal south = number("37.49");
        BigDecimal west = number("127.02");
        BigDecimal north = number("37.51");
        BigDecimal east = number("127.04");

        List<MapMarkerResponse> markers = mapController.getMarkers(37.49, 127.02, 37.51, 127.04, Set.of(HousingType.APT), DealKind.SALE, false);

        assertThat(markers).isNotEmpty();
        assertThat(markers).allSatisfy(marker -> {
            assertThat(marker.latitude()).isBetween(south, north);
            assertThat(marker.longitude()).isBetween(west, east);
            assertThat(marker.legalDongName()).isNotBlank();
        });
        assertThat(markers).extracting(MapMarkerResponse::id).doesNotHaveDuplicates();
        assertThat(markers).anySatisfy(marker -> assertThat(marker.areaPrices()).isNotEmpty());
    }

    @Test
    void 건물이_없는_범위는_빈_목록이다() {
        List<MapMarkerResponse> markers = mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.SALE, false);

        assertThat(markers).isEmpty();
    }

    @Test
    void 꼭짓점이_뒤바뀌면_400() {
        assertThatThrownBy(() -> mapController.getMarkers(
                37.51, 127.02, 37.49, 127.04, Set.of(HousingType.APT), DealKind.SALE, false))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> mapController.getMarkers(
                37.49, 127.04, 37.51, 127.02, Set.of(HousingType.APT), DealKind.SALE, false))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    @Timeout(10)
    void 좌표가_위도_경도의_범위를_벗어나면_오래_계산하지_않고_400() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(mapController).build();
        for (String value : List.of("1e50000000", "-1e50000000", "NaN", "Infinity", "91")) {
            mockMvc.perform(get("/api/map/markers")
                            .param("swLat", "37.0").param("swLng", "125.0").param("neLat", value).param("neLng", "125.1"))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(get("/api/map/markers")
                        .param("swLat", "37.0").param("swLng", "125.0").param("neLat", "37.1").param("neLng", "181"))
                .andExpect(status().isBadRequest());
        // 0 에 아주 가까운 값도 오래 걸리지 않는다
        mockMvc.perform(get("/api/map/markers")
                        .param("swLat", "1e-50000000").param("swLng", "125.0").param("neLat", "0.1").param("neLng", "125.1"))
                .andExpect(status().isOk());
    }

    @Test
    void 범위가_너무_넓으면_400() {
        assertThatThrownBy(() -> mapController.getMarkers(
                37.0, 127.0, 37.11, 127.1, Set.of(HousingType.APT), DealKind.SALE, false))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> mapController.getMarkers(
                37.0, 127.0, 37.1, 127.19, Set.of(HousingType.APT), DealKind.SALE, false))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void 가장_큰_화면이_묻는_범위는_받는다() {
        assertThat(mapController.getMarkers(
                SEA_SOUTH, SEA_WEST, SEA_NORTH, 125.18, Set.of(HousingType.APT), DealKind.SALE, false)).isEmpty();
    }

    @Test
    void 지역_요약은_단위가_커질수록_지역_수가_준다() {
        CollectedData.assumeLoaded(jdbcTemplate);
        List<RegionSummaryResponse> sidos = mapController.getRegionSummaries(RegionUnit.SIDO, Set.of(HousingType.APT), DealKind.SALE);
        List<RegionSummaryResponse> sigungus = mapController.getRegionSummaries(RegionUnit.SIGUNGU, Set.of(HousingType.APT), DealKind.SALE);
        List<RegionSummaryResponse> dongs = mapController.getRegionSummaries(RegionUnit.DONG, Set.of(HousingType.APT), DealKind.SALE);

        assertThat(sidos).isNotEmpty();
        assertThat(sigungus).hasSizeGreaterThan(sidos.size());
        assertThat(dongs).hasSizeGreaterThan(sigungus.size());
        assertThat(sidos).extracting(RegionSummaryResponse::name).doesNotHaveDuplicates();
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

    @Test
    void 요청한_주거_형태의_좌표가_있는_건물만_돌려준다() {
        long apartment = insertBuilding("APT", "0000000000100010001", "테스트아파트", "37.05", "125.05", null);
        long officetel = insertBuilding("OFFI", "0000000000100010001", "테스트오피스텔", "37.05", "125.05", null);
        long unnamedRowHouse = insertBuilding("ROW", "0000000000100020000", null, "37.06", "125.06", null);
        insertBuilding("APT", "0000000000100030000", "좌표없는아파트", null, null, null);

        assertThat(mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.SALE, false))
                .extracting(MapMarkerResponse::id).containsExactly(apartment);
        assertThat(mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.OFFI), DealKind.SALE, false))
                .extracting(MapMarkerResponse::id).containsExactly(officetel);
        // 주거 형태를 여러 개 고르면 고른 형태의 건물이 모두 나온다
        assertThat(mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT, HousingType.OFFI), DealKind.SALE, false))
                .extracting(MapMarkerResponse::id).containsExactlyInAnyOrder(apartment, officetel);
        // 이름이 없는 건물도 마커로 나온다. 이름은 null 이고 화면이 법정동 이름과 지번으로 대신한다
        assertThat(mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.ROW), DealKind.SALE, false))
                .singleElement()
                .satisfies(marker -> {
                    assertThat(marker.id()).isEqualTo(unnamedRowHouse);
                    assertThat(marker.name()).isNull();
                    assertThat(marker.legalDongName()).isEqualTo("테스트동");
                    assertThat(marker.jibun()).isEqualTo("1");
                    assertThat(marker.areaPrices()).isEmpty();
                });
    }

    @Test
    void 전용면적마다_마지막으로_거래된_달의_평균과_거래_수를_붙인다() {
        long building = insertBuilding("APT", "0000000000100010001", "테스트아파트", "37.05", "125.05", null);
        insertTrade(building, "2026-03-05", 10000, "84.5", false);
        insertTrade(building, "2026-05-02", 12000, "84.5", false);
        insertTrade(building, "2026-05-20", 14000, "84.5", false);
        insertTrade(building, "2026-05-25", 99999, "84.5", true);
        insertTrade(building, "2026-04-30", 8000, "59.9", false);
        // 건물에 붙지 못한 거래는 어느 건물에도 세지 않는다
        insertTrade(null, "2026-06-01", 77777, "84.5", false);

        List<MapMarkerResponse> markers = mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.SALE, false);

        assertThat(markers).singleElement().satisfies(marker -> {
            assertThat(marker.areaPrices()).hasSize(2);
            MapMarkerResponse.AreaPrice small = marker.areaPrices().get(0);
            assertThat(small.exclusiveArea()).isEqualByComparingTo("59.9");
            assertThat(small.dealCount()).isEqualTo(1);
            assertThat(small.avgAmount()).isEqualTo(8000);
            assertThat(small.lastYearMonth()).isEqualTo("202604");
            assertThat(small.lastDealCount()).isEqualTo(1);
            MapMarkerResponse.AreaPrice large = marker.areaPrices().get(1);
            assertThat(large.exclusiveArea()).isEqualByComparingTo("84.5");
            assertThat(large.dealCount()).isEqualTo(3);
            assertThat(large.avgAmount()).isEqualTo(13000);
            assertThat(large.lastYearMonth()).isEqualTo("202605");
            assertThat(large.lastDealCount()).isEqualTo(2);
        });
    }

    @Test
    void 전용면적마다_1제곱미터_안에서_공급면적이_있고_세대수가_가장_많은_평형의_공급면적과_세대수를_붙인다() {
        long building = insertBuilding("APT", "0000000000100010001", "테스트아파트", "37.05", "125.05", null);
        insertAreaType(building, "84.4", "110.1", 100);
        insertAreaType(building, "84.9", "112.2", 300);
        // 세대수가 더 많아도 공급면적을 모르거나 1㎡ 이상 다른 평형은 붙지 않는다
        insertAreaType(building, "84.7", 900);
        insertAreaType(building, "85.5", "120.0", 900);
        // 59.9㎡ 에 가까운 평형에는 공급면적이 없다
        insertAreaType(building, "59.9", 50);
        for (String area : List.of("84.5", "59.9")) {
            insertTrade(building, "2026-05-02", 12000, area, false);
            insertRent(building, "2026-05-02", 60000, 0, area);
            insertRent(building, "2026-05-02", 1000, 60, area);
        }

        MapMarkerResponse sale = mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.SALE, false).getFirst();
        MapMarkerResponse jeonse = mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.JEONSE, false).getFirst();
        MapMarkerResponse monthlyRent = mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.MONTHLY_RENT, false).getFirst();

        for (MapMarkerResponse marker : List.of(sale, jeonse)) {
            assertThat(marker.areaPrices()).hasSize(2);
            assertThat(marker.areaPrices().getFirst().supplyArea()).isNull();
            assertThat(marker.areaPrices().getFirst().householdCount()).isNull();
            assertThat(marker.areaPrices().getLast().supplyArea()).isEqualByComparingTo("112.2");
            assertThat(marker.areaPrices().getLast().householdCount()).isEqualTo(300);
        }
        assertThat(monthlyRent.monthlyRents()).hasSize(2);
        assertThat(monthlyRent.monthlyRents().getFirst().supplyArea()).isNull();
        assertThat(monthlyRent.monthlyRents().getLast().supplyArea()).isEqualByComparingTo("112.2");
        assertThat(monthlyRent.monthlyRents().getLast().householdCount()).isEqualTo(300);
    }

    @Test
    void 마커에_사용승인일이_붙고_모르면_비어_있다() {
        long known = insertBuilding("APT", "0000000000100010000", "준공일을아는단지", "37.05", "125.05", null);
        long unknown = insertBuilding("APT", "0000000000100020000", "준공일을모르는단지", "37.06", "125.06", null);
        jdbcTemplate.update("update building set approved_date = date '1997-03-20' where id = ?", known);

        List<MapMarkerResponse> markers = mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.SALE, false);

        assertThat(markers).filteredOn(marker -> marker.id() == known).extracting(MapMarkerResponse::approvedDate).containsExactly(LocalDate.of(1997, 3, 20));
        assertThat(markers).filteredOn(marker -> marker.id() == unknown).extracting(MapMarkerResponse::approvedDate).containsOnlyNulls().hasSize(1);
    }

    @Test
    void 거래가_있는_건물만_달라고_하면_그_거래_유형의_거래가_없는_건물은_빠진다() {
        long sold = insertBuilding("APT", "0000000000100010001", "매매있는아파트", "37.05", "125.05", null);
        long rented = insertBuilding("APT", "0000000000100010002", "전세만있는아파트", "37.06", "125.06", null);
        insertBuilding("APT", "0000000000100010003", "거래없는아파트", "37.07", "125.07", null);
        insertTrade(sold, "2026-05-02", 12000, "84.5", false);
        insertRent(rented, "2026-05-02", 5000, 0, "84.5");

        assertThat(mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.SALE, false)).hasSize(3);
        assertThat(mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.SALE, true))
                .extracting(MapMarkerResponse::id).containsExactly(sold);
        assertThat(mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.JEONSE, true))
                .extracting(MapMarkerResponse::id).containsExactly(rented);
    }

    @Test
    void 전세를_고르면_마커의_가격은_월세가_없는_전월세_거래의_보증금이다() {
        long building = insertBuilding("APT", "0000000000100010001", "테스트아파트", "37.05", "125.05", null);
        insertRent(building, "2026-03-05", 50000, 0, "84.5");
        insertRent(building, "2026-05-02", 60000, 0, "84.5");
        insertRent(building, "2026-05-20", 64000, 0, "84.5");
        // 월세는 전세 가격에 들어가지 않는다. 마지막으로 거래된 달도 전세만으로 정한다
        insertRent(building, "2026-06-10", 10000, 200, "84.5");
        insertRent(building, "2026-06-11", 5000, 100, "59.9");
        // 건물에 붙지 못한 거래는 어느 건물에도 세지 않는다
        insertRent(null, "2026-06-01", 77777, 0, "84.5");
        insertTrade(building, "2026-05-03", 120000, "84.5", false);

        List<MapMarkerResponse> jeonse = mapController.getMarkers(
                SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.JEONSE, false);
        List<MapMarkerResponse> sale = mapController.getMarkers(
                SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.SALE, false);

        assertThat(jeonse).singleElement().satisfies(marker ->
                assertThat(marker.areaPrices()).singleElement().satisfies(price -> {
                    assertThat(price.exclusiveArea()).isEqualByComparingTo("84.5");
                    assertThat(price.dealCount()).isEqualTo(3);
                    assertThat(price.avgAmount()).isEqualTo(62000);
                    assertThat(price.lastYearMonth()).isEqualTo("202605");
                    assertThat(price.lastDealCount()).isEqualTo(2);
                }));
        // 매매를 고르면 전월세가 섞이지 않는다
        assertThat(sale).singleElement().satisfies(marker ->
                assertThat(marker.areaPrices()).singleElement().satisfies(price -> {
                    assertThat(price.dealCount()).isEqualTo(1);
                    assertThat(price.avgAmount()).isEqualTo(120000);
                }));
    }

    @Test
    void 월세를_고르면_마커에_전용면적마다_가장_최근_월세_계약_한_건의_보증금과_월세가_붙는다() {
        long building = insertBuilding("APT", "0000000000100010001", "테스트아파트", "37.05", "125.05", null);
        insertRent(building, "2026-03-05", 20000, 150, "84.5");
        insertRent(building, "2026-05-20", 10000, 200, "84.5");
        // 같은 날 계약이 여럿이면 나중에 저장된 것이 가장 최근 계약이다. 값은 평균하지 않는다
        insertRent(building, "2026-05-20", 30000, 100, "84.5");
        insertRent(building, "2026-04-01", 1000, 60, "59.9");
        // 전세, 매매, 건물에 붙지 못한 월세는 들어가지 않는다. 가장 최근 계약도 월세만으로 정한다
        insertRent(building, "2026-06-10", 60000, 0, "84.5");
        insertTrade(building, "2026-06-11", 120000, "84.5", false);
        insertRent(null, "2026-06-12", 77777, 77, "84.5");

        List<MapMarkerResponse> markers = mapController.getMarkers(
                SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.MONTHLY_RENT, false);

        assertThat(markers).singleElement().satisfies(marker -> {
            // 매매·전세의 요약은 월세를 물었을 때 오지 않는다
            assertThat(marker.areaPrices()).isEmpty();
            assertThat(marker.monthlyRents()).hasSize(2);
            MapMarkerResponse.MonthlyRent small = marker.monthlyRents().get(0);
            assertThat(small.exclusiveArea()).isEqualByComparingTo("59.9");
            assertThat(small.dealCount()).isEqualTo(1);
            assertThat(small.deposit()).isEqualTo(1000);
            assertThat(small.monthlyRent()).isEqualTo(60);
            assertThat(small.dealDate()).isEqualTo(LocalDate.of(2026, 4, 1));
            MapMarkerResponse.MonthlyRent large = marker.monthlyRents().get(1);
            assertThat(large.exclusiveArea()).isEqualByComparingTo("84.5");
            assertThat(large.dealCount()).isEqualTo(3);
            assertThat(large.deposit()).isEqualTo(30000);
            assertThat(large.monthlyRent()).isEqualTo(100);
            assertThat(large.dealDate()).isEqualTo(LocalDate.of(2026, 5, 20));
        });
        // 매매나 전세를 물으면 월세 요약은 오지 않는다
        assertThat(mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.JEONSE, false))
                .singleElement().satisfies(marker -> {
                    assertThat(marker.monthlyRents()).isEmpty();
                    assertThat(marker.areaPrices()).singleElement().satisfies(price -> assertThat(price.avgAmount()).isEqualTo(60000));
                });
    }

    @Test
    void 월세_거래가_있는_건물만_달라고_하면_전세나_매매만_있는_건물은_빠진다() {
        long monthly = insertBuilding("APT", "0000000000100010001", "월세있는아파트", "37.05", "125.05", null);
        long jeonse = insertBuilding("APT", "0000000000100010002", "전세만있는아파트", "37.06", "125.06", null);
        long sold = insertBuilding("APT", "0000000000100010003", "매매만있는아파트", "37.07", "125.07", null);
        insertRent(monthly, "2026-05-02", 1000, 50, "84.5");
        insertRent(jeonse, "2026-05-02", 5000, 0, "84.5");
        insertTrade(sold, "2026-05-02", 12000, "84.5", false);

        assertThat(mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.MONTHLY_RENT, false)).hasSize(3);
        assertThat(mapController.getMarkers(SEA_SOUTH, SEA_WEST, SEA_NORTH, SEA_EAST, Set.of(HousingType.APT), DealKind.MONTHLY_RENT, true))
                .extracting(MapMarkerResponse::id).containsExactly(monthly);
    }

    @Test
    void 적재된_자료에서_월세_마커는_보증금과_월세와_계약일을_모두_갖는다() {
        CollectedData.assumeLoaded(jdbcTemplate);

        List<MapMarkerResponse> markers = mapController.getMarkers(37.49, 127.02, 37.51, 127.04, Set.of(HousingType.APT), DealKind.MONTHLY_RENT, true);

        assertThat(markers).isNotEmpty();
        assertThat(markers).allSatisfy(marker -> {
            assertThat(marker.monthlyRents()).isNotEmpty();
            assertThat(marker.monthlyRents()).extracting(MapMarkerResponse.MonthlyRent::exclusiveArea).doesNotHaveDuplicates();
            assertThat(marker.monthlyRents()).allSatisfy(rent -> {
                assertThat(rent.dealCount()).isPositive();
                assertThat(rent.monthlyRent()).isPositive();
                assertThat(rent.deposit()).isNotNegative();
                assertThat(rent.dealDate()).isNotNull();
            });
        });
    }

    @Test
    void 지역_요약에_월세를_물으면_400() throws Exception {
        assertThatThrownBy(() -> mapController.getRegionSummaries(RegionUnit.SIGUNGU, Set.of(HousingType.APT), DealKind.MONTHLY_RENT))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(mapController).build();
        mockMvc.perform(get("/api/map/region-summaries").param("unit", "SIGUNGU").param("dealKind", "MONTHLY_RENT"))
                .andExpect(status().isBadRequest());
        // 마커는 월세를 받는다
        mockMvc.perform(get("/api/map/markers")
                        .param("swLat", "37.0").param("swLng", "125.0").param("neLat", "37.1").param("neLng", "125.1").param("dealKind", "MONTHLY_RENT"))
                .andExpect(status().isOk());
    }

    @Test
    void 전세를_고르면_지역_요약의_가격은_최근_1년_전세_보증금이다() {
        jdbcTemplate.update("insert into legal_dong (sigungu_code, legal_dong_code, sido_name, sigungu_name, sigungu_display_name) values (?, '00000', '테스트도', '테스트구', '테스트구')", SIGUNGU);
        long building = insertBuilding("APT", "0000000000100010001", "테스트아파트", "37.05", "125.05", null);
        insertAreaType(building, "84.5", 100);
        String lastMonth = LocalDate.now().minusMonths(1).toString();
        insertRent(building, lastMonth, 50000, 0, "84.5");
        insertRent(building, lastMonth, 54000, 0, "84.5");
        // 월세, 1년이 넘은 전세, 건물에 붙지 못한 전세, 매매는 들어가지 않는다
        insertRent(building, lastMonth, 10000, 200, "84.5");
        insertRent(building, LocalDate.now().minusYears(2).toString(), 10000, 0, "84.5");
        insertRent(null, lastMonth, 77777, 0, "84.5");
        insertTrade(building, lastMonth, 120000, "84.5", false);

        assertThat(testRegion(DealKind.JEONSE)).satisfies(region -> {
            assertThat(region.representativeArea()).isEqualTo(84);
            assertThat(region.averageAmount()).isEqualTo(52000);
        });
        assertThat(testRegion(DealKind.SALE).averageAmount()).isEqualTo(120000);
    }

    @Test
    void 전세_거래가_없는_지역은_건물_수만_있고_가격이_비어_있다() {
        jdbcTemplate.update("insert into legal_dong (sigungu_code, legal_dong_code, sido_name, sigungu_name, sigungu_display_name) values (?, '00000', '테스트도', '테스트구', '테스트구')", SIGUNGU);
        long building = insertBuilding("APT", "0000000000100010001", "테스트아파트", "37.05", "125.05", null);
        insertAreaType(building, "84.5", 100);
        insertTrade(building, LocalDate.now().minusMonths(1).toString(), 120000, "84.5", false);

        assertThat(testRegion(DealKind.JEONSE)).satisfies(region -> {
            assertThat(region.representativeArea()).isNull();
            assertThat(region.averageAmount()).isNull();
        });
    }

    @Test
    void 지역_요약은_요청한_주거_형태의_건물과_거래만_센다() {
        jdbcTemplate.update("insert into legal_dong (sigungu_code, legal_dong_code, sido_name, sigungu_name, sigungu_display_name) values (?, '00000', '테스트도', '테스트구', '테스트구')", SIGUNGU);
        long building = insertBuilding("APT", "0000000000100010001", "테스트아파트", "37.05", "125.05", null);
        jdbcTemplate.update(
                "insert into building_area_type (building_id, exclusive_area, household_count) values (?, 84.5, 100)", building);
        String lastMonth = LocalDate.now().minusMonths(1).toString();
        insertTrade(building, lastMonth, 10000, "84.5", false);
        insertTrade(building, lastMonth, 12000, "84.5", false);
        insertTrade(null, lastMonth, 77777, "84.5", false);
        // 대장에 없는 평형의 거래는 평형에 붙지 못해 요약에 들어가지 않는다
        insertTrade(building, lastMonth, 99999, "59.9", false);

        assertThat(mapController.getRegionSummaries(RegionUnit.SIGUNGU, Set.of(HousingType.APT), DealKind.SALE))
                .filteredOn(region -> region.name().equals("테스트구"))
                .singleElement()
                .satisfies(region -> {
                    assertThat(region.latitude()).isEqualByComparingTo("37.05");
                    assertThat(region.longitude()).isEqualByComparingTo("125.05");
                    assertThat(region.representativeArea()).isEqualTo(84);
                    assertThat(region.averageAmount()).isEqualTo(11000);
                });
        assertThat(mapController.getRegionSummaries(RegionUnit.SIDO, Set.of(HousingType.APT), DealKind.SALE))
                .extracting(RegionSummaryResponse::name).contains("테스트도");
        assertThat(mapController.getRegionSummaries(RegionUnit.DONG, Set.of(HousingType.APT), DealKind.SALE))
                .extracting(RegionSummaryResponse::name).contains("테스트동");
        assertThat(mapController.getRegionSummaries(RegionUnit.SIGUNGU, Set.of(HousingType.OFFI), DealKind.SALE))
                .extracting(RegionSummaryResponse::name).doesNotContain("테스트구");
    }

    @Test
    void 지역_요약의_대표_평형대는_최근_거래가_있는_평형대_중_세대수가_가장_많은_것이다() {
        jdbcTemplate.update("insert into legal_dong (sigungu_code, legal_dong_code, sido_name, sigungu_name, sigungu_display_name) values (?, '00000', '테스트도', '테스트구', '테스트구')", SIGUNGU);
        String lastMonth = LocalDate.now().minusMonths(1).toString();
        long first = insertBuilding("APT", "0000000000100010001", "첫째아파트", "37.05", "125.05", null);
        insertAreaType(first, "59.5", 300);
        insertAreaType(first, "84.5", 100);
        insertAreaType(first, "114.5", 500);
        insertTrade(first, lastMonth, 7000, "59.5", false);
        insertTrade(first, lastMonth, 10000, "84.5", false);
        insertTrade(first, lastMonth, 12000, "84.5", false);

        // 114㎡대가 세대수는 가장 많지만 최근 거래가 없어서 59㎡대가 대표다
        assertThat(testRegion()).satisfies(region -> {
            assertThat(region.representativeArea()).isEqualTo(59);
            assertThat(region.averageAmount()).isEqualTo(7000);
        });

        long second = insertBuilding("APT", "0000000000100020000", "둘째아파트", "37.06", "125.06", null);
        insertAreaType(second, "84.9", 250);
        insertTrade(second, lastMonth, 20000, "84.9", false);

        // 84㎡대가 두 건물을 더해 350세대로 가장 많아진다. 가격은 건물별 평균(11,000 과 20,000)의 평균이다
        assertThat(testRegion()).satisfies(region -> {
            assertThat(region.representativeArea()).isEqualTo(84);
            assertThat(region.averageAmount()).isEqualTo(15500);
        });
    }

    @Test
    void 경계는_저장된_GeoJSON_을_돌려주고_없으면_null_이다() {
        long withBoundary = insertBuilding("APT", "0000000000100010001", "테스트아파트", "37.05", "125.05", BOUNDARY);
        long withoutBoundary = insertBuilding("APT", "0000000000100020000", "경계없는아파트", "37.06", "125.06", null);

        // DB 가 JSON 을 다시 적으면서 쉼표와 쌍점 뒤에 빈칸을 넣는다
        assertThat(mapController.getBuildingBoundary(withBoundary).boundary().replace(" ", "")).isEqualTo(BOUNDARY);
        assertThat(mapController.getBuildingBoundary(withoutBoundary).boundary()).isNull();
    }

    @Test
    void 없는_건물의_경계를_물으면_건물이_없다는_예외가_난다() {
        assertThatThrownBy(() -> mapController.getBuildingBoundary(-1L)).isInstanceOf(BuildingNotFoundException.class);
    }

    /** 시군구 00000 의 테스트동 1 번지에 건물 한 줄을 넣고 건물 번호를 돌려준다. 이름은 표제부와 도로명주소에 같이 적힌 것으로 넣는다. 좌표와 경계는 null 이면 비워 둔다. */
    private long insertBuilding(String housingType, String pnu, String name, String latitude, String longitude, String boundary) {
        return jdbcTemplate.queryForObject("""
                insert into building (housing_type, pnu, name, title_name, road_address_name, sigungu_code, legal_dong_code, legal_dong_name, jibun,
                                      latitude, longitude, boundary)
                values (?, ?, ?, ?, ?, ?, '00000', '테스트동', '1', cast(? as numeric), cast(? as numeric), cast(? as jsonb))
                returning id
                """, Long.class, housingType, pnu, name, name, name, SIGUNGU, latitude, longitude, boundary);
    }

    private RegionSummaryResponse testRegion() {
        return testRegion(DealKind.SALE);
    }

    private RegionSummaryResponse testRegion(DealKind dealKind) {
        return mapController.getRegionSummaries(RegionUnit.SIGUNGU, Set.of(HousingType.APT), dealKind).stream()
                .filter(region -> region.name().equals("테스트구"))
                .findFirst().orElseThrow();
    }

    /** 공급면적을 모르는 평형을 넣는다. */
    private void insertAreaType(long buildingId, String exclusiveArea, int householdCount) {
        insertAreaType(buildingId, exclusiveArea, null, householdCount);
    }

    private void insertAreaType(long buildingId, String exclusiveArea, String supplyArea, int householdCount) {
        jdbcTemplate.update("""
                insert into building_area_type (building_id, exclusive_area, supply_area, household_count)
                values (?, cast(? as numeric), cast(? as numeric), ?)
                """, buildingId, exclusiveArea, supplyArea, householdCount);
    }

    /**
     * 아파트 매매 한 건을 넣는다. buildingId 가 null 이면 건물에 붙지 못한 거래다.
     * 그 건물에 전용면적이 같은 평형이 있으면 그 평형에 붙이고, 없으면 평형 없이 넣는다.
     */
    private void insertTrade(Long buildingId, String dealDate, int dealAmount, String exclusiveArea, boolean isCanceled) {
        jdbcTemplate.update("""
                insert into sale_transaction (building_id, building_area_type_id, housing_type, sigungu_code, legal_dong_name,
                                              jibun, complex_name, deal_date, deal_amount, exclusive_area, floor, is_canceled)
                select sale.building_id,
                       (select id from building_area_type t
                        where t.building_id = sale.building_id and t.exclusive_area = sale.exclusive_area),
                       'APT', ?, '테스트동', '1', '테스트', cast(? as date), ?, sale.exclusive_area, 3, ?
                from (values (cast(? as bigint), cast(? as numeric))) sale (building_id, exclusive_area)
                """, SIGUNGU, dealDate, dealAmount, isCanceled, buildingId, exclusiveArea);
    }

    /**
     * 아파트 전월세 한 건을 넣는다. monthlyRent 가 0 이면 전세다. buildingId 가 null 이면 건물에 붙지 못한 거래다.
     * 그 건물에 전용면적이 같은 평형이 있으면 그 평형에 붙이고, 없으면 평형 없이 넣는다.
     */
    private void insertRent(Long buildingId, String dealDate, int deposit, int monthlyRent, String exclusiveArea) {
        jdbcTemplate.update("""
                insert into rent_transaction (building_id, building_area_type_id, housing_type, sigungu_code, legal_dong_name,
                                              jibun, complex_name, deal_date, deposit, monthly_rent, exclusive_area, floor)
                select rent.building_id,
                       (select id from building_area_type t
                        where t.building_id = rent.building_id and t.exclusive_area = rent.exclusive_area),
                       'APT', ?, '테스트동', '1', '테스트', cast(? as date), ?, ?, rent.exclusive_area, 3
                from (values (cast(? as bigint), cast(? as numeric))) rent (building_id, exclusive_area)
                """, SIGUNGU, dealDate, deposit, monthlyRent, buildingId, exclusiveArea);
    }
}

package com.realestate.transaction.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.realestate.transaction.dto.BuildingDetailResponse;
import com.realestate.transaction.dto.RentResponse;
import com.realestate.transaction.dto.SaleResponse;
import com.realestate.transaction.exception.BuildingNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 건물 상세와 거래 목록 조회. 없는 시군구 00000 에 건물과 거래를 만들어 넣고 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class BuildingControllerTest {

    private static final String SIGUNGU = "00000";

    @Autowired
    BuildingController buildingController;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void 상세는_건물_한_줄의_값과_실거래_면적_대장_평형을_준다() {
        jdbcTemplate.update("insert into legal_dong (sigungu_code, legal_dong_code, sido_name, sigungu_name, sigungu_display_name) values (?, '00000', '테스트도', '테스트구', '테스트구')", SIGUNGU);
        long building = jdbcTemplate.queryForObject("""
                insert into building (housing_type, pnu, name, title_name, road_address_name, sigungu_code, legal_dong_code, legal_dong_name, jibun,
                                      road_address, latitude, longitude, approved_date, household_count, dong_count,
                                      max_floor, parking_count, floor_area_ratio, building_coverage_ratio)
                values ('APT', '0000000000100010000', '테스트아파트', '테스트아파트', '테스트아파트', ?, '00000', '테스트동', '1',
                        '테스트도 테스트구 테스트로 3 (테스트동)', 37.05, 125.05, date '2001-02-03', 300, 4,
                        25, 350, 249.99, 19.5)
                returning id
                """, Long.class, SIGUNGU);
        jdbcTemplate.update("""
                insert into building_area_type (building_id, exclusive_area, supply_area, household_count)
                values (?, 59.9, 80.1, 100), (?, 84.5, null, 200)
                """, building, building);
        insertTrade(building, "테스트", "2026-05-02", 12000, "84.5123");
        insertTrade(building, "테스트", "2026-04-02", 8000, "59.9");
        insertTrade(building, "테스트", "2026-03-02", 11000, "84.5123");

        BuildingDetailResponse detail = buildingController.getBuildingDetail(building);

        assertThat(detail.id()).isEqualTo(building);
        assertThat(detail.name()).isEqualTo("테스트아파트");
        assertThat(detail.regionName()).isEqualTo("테스트도 테스트구");
        assertThat(detail.legalDongName()).isEqualTo("테스트동");
        assertThat(detail.jibun()).isEqualTo("1");
        assertThat(detail.roadAddress()).isEqualTo("테스트도 테스트구 테스트로 3 (테스트동)");
        assertThat(detail.approvedDate()).isEqualTo(LocalDate.of(2001, 2, 3));
        assertThat(detail.householdCount()).isEqualTo(300);
        assertThat(detail.dongCount()).isEqualTo(4);
        assertThat(detail.maxFloor()).isEqualTo(25);
        assertThat(detail.parkingCount()).isEqualTo(350);
        assertThat(detail.floorAreaRatio()).isEqualByComparingTo("249.99");
        assertThat(detail.buildingCoverageRatio()).isEqualByComparingTo("19.5");
        assertThat(detail.latitude()).isEqualByComparingTo("37.05");
        assertThat(detail.longitude()).isEqualByComparingTo("125.05");
        assertThat(detail.exclusiveAreas()).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("59.9"), new BigDecimal("84.5123"));
        assertThat(detail.areaTypes()).extracting(BuildingDetailResponse.AreaType::householdCount).containsExactly(100, 200);
        assertThat(detail.areaTypes().getFirst().supplyArea()).isEqualByComparingTo("80.1");
        assertThat(detail.areaTypes().getLast().supplyArea()).isNull();
        assertThat(detail.areaTypesMatchTrades()).isTrue();
    }

    @Test
    void 대장의_평형이_실거래_면적과_맞지_않아도_평형은_주고_맞지_않는다고_알린다() {
        long building = insertBareBuilding("APT", "0000000000100010000");
        jdbcTemplate.update("update building set household_count = 500 where id = ?", building);
        jdbcTemplate.update("""
                insert into building_area_type (building_id, exclusive_area, supply_area, household_count)
                values (?, 84.5, 112.2, 10), (?, 94.8, 125.0, 490)
                """, building, building);
        insertTrade(building, "테스트", "2026-05-02", 12000, "84.5");

        BuildingDetailResponse detail = buildingController.getBuildingDetail(building);

        assertThat(detail.areaTypes()).extracting(BuildingDetailResponse.AreaType::householdCount).containsExactly(10, 490);
        assertThat(detail.areaTypesMatchTrades()).isFalse();
    }

    @Test
    void 이름도_거래도_없는_건물은_이름이_null_이고_목록이_비어_있다() {
        long building = insertBareBuilding("ROW", "0000000000100020000");

        BuildingDetailResponse detail = buildingController.getBuildingDetail(building);

        assertThat(detail.name()).isNull();
        // 법정동에 없는 시군구라 지역 이름을 모른다
        assertThat(detail.regionName()).isNull();
        assertThat(detail.maxFloor()).isNull();
        assertThat(detail.latitude()).isNull();
        assertThat(detail.exclusiveAreas()).isEmpty();
        assertThat(detail.areaTypes()).isEmpty();
        assertThat(buildingController.getSales(building)).isEmpty();
        assertThat(buildingController.getRents(building)).isEmpty();
    }

    @Test
    void 이름은_출처_가운데_한_이름이_다른_이름에_들어_있을_때만_보이고_맞는_것이_없으면_비어_있다() {
        long agreed = insertBareBuilding("ROW", "0000000000100020000");
        long disagreed = insertBareBuilding("ROW", "0000000000100030000");
        long single = insertBareBuilding("ROW", "0000000000100040000");
        jdbcTemplate.update("update building set name = '대장 이름', title_name = '대장 이름', trade_name = '대장이름(1-2)' where id = ?", agreed);
        jdbcTemplate.update("update building set name = '대장 이름', title_name = '대장 이름', trade_name = '다른이름' where id = ?", disagreed);
        jdbcTemplate.update("update building set name = '도로명 이름', road_address_name = '도로명 이름' where id = ?", single);

        assertThat(buildingController.getBuildingDetail(agreed).name()).isEqualTo("대장 이름");
        assertThat(buildingController.getBuildingDetail(disagreed).name()).isNull();
        assertThat(buildingController.getBuildingDetail(single).name()).isNull();
    }

    @Test
    void 매매_목록은_최근_계약일부터_오고_실거래의_단지명이_붙는다() {
        long building = insertBareBuilding("APT", "0000000000100010000");
        long other = insertBareBuilding("APT", "0000000000100020000");
        insertTrade(building, "테스트1차", "2026-03-02", 11000, "84.5");
        insertTrade(building, "테스트2차", "2026-05-02", 12000, "84.5");
        insertTrade(building, null, "2026-04-02", 8000, "59.9");
        insertTrade(other, "다른건물", "2026-06-02", 9000, "59.9");
        // 건물에 붙지 못한 거래는 어느 건물의 목록에도 나오지 않는다
        insertTrade(null, "테스트1차", "2026-06-03", 9000, "84.5");

        List<SaleResponse> sales = buildingController.getSales(building);

        assertThat(sales).extracting(SaleResponse::complexName).containsExactly("테스트2차", null, "테스트1차");
        assertThat(sales).extracting(SaleResponse::dealDate)
                .containsExactly(LocalDate.of(2026, 5, 2), LocalDate.of(2026, 4, 2), LocalDate.of(2026, 3, 2));
        assertThat(sales.getFirst().dealAmount()).isEqualTo(12000);
        assertThat(sales.getFirst().exclusiveArea()).isEqualByComparingTo("84.5");
        assertThat(sales.getFirst().floor()).isEqualTo(3);
        assertThat(sales.getFirst().isCanceled()).isFalse();
    }

    @Test
    void 전월세_목록은_최근_계약일부터_오고_전세와_월세가_같이_온다() {
        long building = insertBareBuilding("APT", "0000000000100010000");
        long other = insertBareBuilding("APT", "0000000000100020000");
        insertRent(building, "테스트1차", "2026-03-02", 50000, 0, "신규", false);
        insertRent(building, "테스트2차", "2026-05-02", 10000, 150, "갱신", true);
        insertRent(building, null, "2026-04-02", 48000, 0, null, false);
        insertRent(other, "다른건물", "2026-06-02", 30000, 0, "신규", false);
        // 건물에 붙지 못한 거래는 어느 건물의 목록에도 나오지 않는다
        insertRent(null, "테스트1차", "2026-06-03", 30000, 0, "신규", false);
        // 매매는 전월세 목록에 섞이지 않는다
        insertTrade(building, "테스트1차", "2026-06-04", 120000, "84.5");

        List<RentResponse> rents = buildingController.getRents(building);

        assertThat(rents).extracting(RentResponse::complexName).containsExactly("테스트2차", null, "테스트1차");
        assertThat(rents).extracting(RentResponse::monthlyRent).containsExactly(150, 0, 0);
        assertThat(rents).extracting(RentResponse::contractType).containsExactly("갱신", null, "신규");
        assertThat(rents.getFirst().dealDate()).isEqualTo(LocalDate.of(2026, 5, 2));
        assertThat(rents.getFirst().deposit()).isEqualTo(10000);
        assertThat(rents.getFirst().exclusiveArea()).isEqualByComparingTo("84.5");
        assertThat(rents.getFirst().floor()).isEqualTo(3);
        assertThat(rents.getFirst().usedRenewalRight()).isTrue();
        assertThat(rents.getLast().usedRenewalRight()).isFalse();
        assertThat(buildingController.getSales(building)).hasSize(1);
    }

    @Test
    void 화면_글은_이름과_지역으로_제목을_만들고_설명에_해제되지_않은_최근_매매를_적는다() {
        jdbcTemplate.update("insert into legal_dong (sigungu_code, legal_dong_code, sido_name, sigungu_name, sigungu_display_name) values (?, '00000', '테스트도', '테스트시테스트구', '테스트시 테스트구')", SIGUNGU);
        long building = insertBareBuilding("APT", "0000000000100010000");
        jdbcTemplate.update("""
                update building set name = '테스트 <1차> & 아파트', title_name = '테스트 <1차> & 아파트', road_address_name = '테스트 <1차> & 아파트',
                                    jibun = '316-1', approved_date = date '1979-08-30', household_count = 4423
                where id = ?
                """, building);
        insertTrade(building, "테스트", "2026-12-02", 332000, "84.43");
        insertTrade(building, "테스트", "2026-11-02", 300000, "76.79");
        // 해제된 거래는 더 최근이어도 적지 않는다
        insertTrade(building, "테스트", "2026-12-20", 999000, "84.43");
        jdbcTemplate.update("update sale_transaction set is_canceled = true where building_id = ? and deal_amount = 999000", building);
        // 매매가 있으면 전월세는 적지 않는다
        insertRent(building, "테스트", "2026-12-25", 20000, 165, "신규", false);

        String head = buildingController.getPageHead(building);

        String title = "테스트 &lt;1차&gt; &amp; 아파트 실거래가 · 테스트시 테스트구 테스트동 | 실거래뷰";
        String description = "테스트도 테스트시 테스트구 테스트동 316-1 아파트. 4,423세대, 1979년 준공. "
                + "최근 매매 2026.12.02 33억 2,000만원(전용 84㎡, 3층). 매매·전세·월세 실거래가를 지도에서 확인하세요.";
        String url = "https://silgeoraeview.com/buildings/" + building;
        assertThat(head.lines()).containsExactly(
                "<title>" + title + "</title>",
                "<meta name=\"description\" content=\"" + description + "\" />",
                "<link rel=\"canonical\" href=\"" + url + "\" />",
                "<meta property=\"og:url\" content=\"" + url + "\" />",
                "<meta property=\"og:title\" content=\"" + title + "\" />",
                "<meta property=\"og:description\" content=\"" + description + "\" />");
        assertThat(buildingController.getBuildingDetail(building).pageTitle())
                .isEqualTo("테스트 <1차> & 아파트 실거래가 · 테스트시 테스트구 테스트동 | 실거래뷰");
    }

    @Test
    void 화면_글은_매매가_없으면_최근_전월세를_적고_억_단위로_떨어지는_금액은_만원을_적지_않는다() {
        long monthly = insertBareBuilding("OFFI", "0000000000100010000");
        long jeonse = insertBareBuilding("OFFI", "0000000000100020000");
        insertRent(monthly, "테스트", "2026-12-10", 18000, 35, "신규", false);
        insertRent(monthly, "테스트", "2026-11-10", 50000, 0, "신규", false);
        insertRent(jeonse, "테스트", "2026-12-14", 110000, 0, "신규", false);

        assertThat(buildingController.getPageHead(monthly))
                .contains("content=\"테스트동 오피스텔. 최근 월세 2026.12.10 보증금 1억 8,000만원·월 35만원(전용 85㎡). 매매·전세·월세 실거래가를 지도에서 확인하세요.\"");
        assertThat(buildingController.getPageHead(jeonse))
                .contains("content=\"테스트동 오피스텔. 최근 전세 2026.12.14 11억원(전용 85㎡). 매매·전세·월세 실거래가를 지도에서 확인하세요.\"");
    }

    @Test
    void 화면_글은_이름이_없으면_동과_지번을_이름_자리에_쓰고_거래가_없으면_없다고_적는다() {
        long building = insertBareBuilding("ROW", "0000000000100020000");
        jdbcTemplate.update("update building set jibun = '386-79', household_count = 2 where id = ?", building);

        String head = buildingController.getPageHead(building);

        // 법정동에 없는 시군구라 지역 이름을 모른다
        assertThat(head).contains("<title>테스트동 386-79 실거래가 · 테스트동 | 실거래뷰</title>");
        assertThat(head).contains("content=\"테스트동 386-79 연립·다세대. 2세대. 아직 신고된 실거래가 없습니다.\"");
    }

    @Test
    void 없는_건물의_화면_글은_검색_결과에_올리지_말라는_줄이다() {
        assertThat(buildingController.getPageHead(-1L).lines())
                .containsExactly("<title>실거래뷰</title>", "<meta name=\"robots\" content=\"noindex\" />");
    }

    @Test
    void 없는_건물을_물으면_건물이_없다는_예외가_난다() {
        assertThatThrownBy(() -> buildingController.getBuildingDetail(-1L)).isInstanceOf(BuildingNotFoundException.class);
        assertThatThrownBy(() -> buildingController.getSales(-1L)).isInstanceOf(BuildingNotFoundException.class);
        assertThatThrownBy(() -> buildingController.getRents(-1L)).isInstanceOf(BuildingNotFoundException.class);
    }

    /** 꼭 있어야 하는 칸만 채운 건물 한 줄을 넣고 건물 번호를 돌려준다. */
    private long insertBareBuilding(String housingType, String pnu) {
        return jdbcTemplate.queryForObject("""
                insert into building (housing_type, pnu, sigungu_code, legal_dong_code, legal_dong_name)
                values (?, ?, ?, '00000', '테스트동')
                returning id
                """, Long.class, housingType, pnu, SIGUNGU);
    }

    /** 아파트 매매 한 건을 넣는다. buildingId 가 null 이면 건물에 붙지 못한 거래다. */
    private void insertTrade(Long buildingId, String complexName, String dealDate, int dealAmount, String exclusiveArea) {
        jdbcTemplate.update("""
                insert into sale_transaction (building_id, housing_type, sigungu_code, legal_dong_name, jibun, complex_name,
                                              deal_date, deal_amount, exclusive_area, floor)
                values (?, 'APT', ?, '테스트동', '1', ?, cast(? as date), ?, cast(? as numeric), 3)
                """, buildingId, SIGUNGU, complexName, dealDate, dealAmount, exclusiveArea);
    }

    /** 전용 84.5㎡ 아파트 전월세 한 건을 넣는다. monthlyRent 가 0 이면 전세다. buildingId 가 null 이면 건물에 붙지 못한 거래다. */
    private void insertRent(Long buildingId, String complexName, String dealDate, int deposit, int monthlyRent,
                            String contractType, boolean usedRenewalRight) {
        jdbcTemplate.update("""
                insert into rent_transaction (building_id, housing_type, sigungu_code, legal_dong_name, jibun, complex_name,
                                              deal_date, deposit, monthly_rent, exclusive_area, floor, contract_type,
                                              used_renewal_right)
                values (?, 'APT', ?, '테스트동', '1', ?, cast(? as date), ?, ?, 84.5, 3, ?, ?)
                """, buildingId, SIGUNGU, complexName, dealDate, deposit, monthlyRent, contractType, usedRenewalRight);
    }
}

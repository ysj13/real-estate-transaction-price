package com.realestate.transaction.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.realestate.transaction.dto.BuildingDetailResponse;
import com.realestate.transaction.dto.TradeResponse;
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
        jdbcTemplate.update("insert into collection_target (sigungu_code, name) values (?, '테스트도 테스트구')", SIGUNGU);
        long building = jdbcTemplate.queryForObject("""
                insert into building (housing_type, pnu, name, sigungu_code, legal_dong_code, legal_dong_name, jibun,
                                      road_address, latitude, longitude, approved_date, household_count, dong_count,
                                      max_floor, parking_count, floor_area_ratio, building_coverage_ratio)
                values ('APT', '0000000000100010000', '테스트아파트', ?, '00000', '테스트동', '1',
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
    }

    @Test
    void 이름도_거래도_없는_건물은_이름이_null_이고_목록이_비어_있다() {
        long building = insertBareBuilding("DET", "0000000000100020000");

        BuildingDetailResponse detail = buildingController.getBuildingDetail(building);

        assertThat(detail.name()).isNull();
        // 수집 대상에 없는 시군구라 지역 이름을 모른다
        assertThat(detail.regionName()).isNull();
        assertThat(detail.maxFloor()).isNull();
        assertThat(detail.latitude()).isNull();
        assertThat(detail.exclusiveAreas()).isEmpty();
        assertThat(detail.areaTypes()).isEmpty();
        assertThat(buildingController.getTrades(building)).isEmpty();
    }

    @Test
    void 거래_목록은_최근_계약일부터_오고_실거래의_단지명이_붙는다() {
        long building = insertBareBuilding("APT", "0000000000100010000");
        long other = insertBareBuilding("APT", "0000000000100020000");
        insertTrade(building, "테스트1차", "2026-03-02", 11000, "84.5");
        insertTrade(building, "테스트2차", "2026-05-02", 12000, "84.5");
        insertTrade(building, null, "2026-04-02", 8000, "59.9");
        insertTrade(other, "다른건물", "2026-06-02", 9000, "59.9");
        // 건물에 붙지 못한 거래는 어느 건물의 목록에도 나오지 않는다
        insertTrade(null, "테스트1차", "2026-06-03", 9000, "84.5");

        List<TradeResponse> trades = buildingController.getTrades(building);

        assertThat(trades).extracting(TradeResponse::complexName).containsExactly("테스트2차", null, "테스트1차");
        assertThat(trades).extracting(TradeResponse::dealDate)
                .containsExactly(LocalDate.of(2026, 5, 2), LocalDate.of(2026, 4, 2), LocalDate.of(2026, 3, 2));
        assertThat(trades.getFirst().dealAmount()).isEqualTo(12000);
        assertThat(trades.getFirst().exclusiveArea()).isEqualByComparingTo("84.5");
        assertThat(trades.getFirst().floor()).isEqualTo(3);
        assertThat(trades.getFirst().isCanceled()).isFalse();
    }

    @Test
    void 없는_건물을_물으면_건물이_없다는_예외가_난다() {
        assertThatThrownBy(() -> buildingController.getBuildingDetail(-1L)).isInstanceOf(BuildingNotFoundException.class);
        assertThatThrownBy(() -> buildingController.getTrades(-1L)).isInstanceOf(BuildingNotFoundException.class);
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
}

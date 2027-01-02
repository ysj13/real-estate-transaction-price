package com.realestate.transaction.building;

import static com.realestate.transaction.building.ComplexPriceFileReaderTest.line;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 작은 대장 원본을 개발 DB 에 넣고 건물을 만들어 본다. 테스트가 끝나면 되돌린다.
 * 실제 자료와 섞이지 않게 없는 시군구 00000 을 쓴다. 필지는 법정동 00000(시험동)의 1 ~ 5번지와 산 12-3 이다.
 * <ul>
 *   <li>1번지: 아파트 101동 1호, 오피스텔 4호</li>
 *   <li>2번지: 아파트 201동·202동 6호. 1번지와 공동주택코드가 같다. 부속지번 9번지</li>
 *   <li>3번지: 다세대 8호</li>
 *   <li>4번지, 산 12-3: 다세대. 4번지는 산 12-3 을, 두 필지 모두 8번지를 부속지번으로 적었다</li>
 *   <li>5번지: 테스트 하나가 따로 넣는다</li>
 *   <li>법정동 00001 의 1번지: 다세대. 법정동(legal_dong)에 없는 법정동이라 이름을 찾지 못한다</li>
 * </ul>
 */
@SpringBootTest
@Transactional
class BuildingLoaderTest {

    private static final String SIGUNGU = "00000";
    private static final String SIGUNGU_NAME = "테스트시 테스트구";
    private static final String P1 = "0000000000100010000";
    private static final String P2 = "0000000000100020000";
    private static final String P3 = "0000000000100030000";
    private static final String P4 = "0000000000100040000";
    private static final String P5 = "0000000000100050000";
    private static final String MOUNTAIN = "0000000000200120003";
    private static final String ATTACHED = "0000000000100090000";
    private static final String SHARED_ATTACHED = "0000000000100080000";
    private static final String OTHER_DONG = "0000000001100010000";

    @Autowired
    private BuildingLoader loader;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @TempDir
    private Path directory;

    @BeforeEach
    void 대장_원본과_공동주택가격정보_파일을_만든다() throws IOException {
        jdbcTemplate.update("""
                insert into legal_dong (sigungu_code, legal_dong_code, sido_name, sigungu_name, eup_myeon_dong_name)
                values (?, '00000', '테스트시', '테스트구', '시험동')
                """, SIGUNGU);

        unit(P1, "101동", "02001", "59.5", 1, "79");
        unit(P1, "", "14202", "20.5", 4, "20.5");
        unit(P2, "201동", "02001", "84.9", 2, "105");
        unit(P2, "202동", "02001", "84.9", 3, "106");
        unit(P2, "201동", "02001", "59.5", 1, "79");
        unit(P2, "상가동", "03001", "30", 2, "30");
        unit(P3, "", "02003", "45", 8, "60");
        unit(P4, "", "02003", "40", 3, "50");
        unit(MOUNTAIN, "", "02003", "41", 1, "51");
        unit(OTHER_DONG, "", "02003", "30", 1, "40");

        collectiveTitle("T-1", P1, "101동", "시험아파트", SIGUNGU_NAME + " 시험동 1번지", "2001-02-03", 15, 3);
        collectiveTitle("T-1-O", P1, "", "시험오피스텔", SIGUNGU_NAME + " 시험동 1번지", "2010-05-06", 10, null);
        collectiveTitle("T-2-1", P2, "201동", "시험아파트", SIGUNGU_NAME + " 시험동 2번지", "2000-01-01", 20, 5);
        collectiveTitle("T-2-2", P2, "202동", "시험아파트", SIGUNGU_NAME + " 시험동 2번지", null, 25, null);
        collectiveTitle("T-2-S", P2, "상가동", "시험상가", SIGUNGU_NAME + " 시험동 2번지", "1990-01-01", 30, null);
        collectiveTitle("T-3", P3, "", "시험빌라", SIGUNGU_NAME + " 시험동 3번지", "2015-07-08", 4, 100);
        collectiveTitle("T-4", P4, "", "", SIGUNGU_NAME + " 시험동 4번지", null, 2, null);
        collectiveTitle("T-5", MOUNTAIN, "", "", SIGUNGU_NAME + " 시험동 산 12-3번지", null, 2, null);
        collectiveTitle("T-6", OTHER_DONG, "", "", "다른시 다른구 어느동 1번지", null, 2, null);

        jdbcTemplate.update("""
                insert into register_recap_title (register_key, sigungu_code, legal_dong_code, pnu, building_name,
                                                  total_floor_area, parking_count, floor_area_ratio, building_coverage_ratio)
                values ('R-2', ?, '00000', ?, '시험단지', 1000, 10, 250.126, 20)
                """, SIGUNGU, P2);
        attachedParcel("R-2", P2, ATTACHED);
        attachedParcel("T-4", P4, MOUNTAIN);
        attachedParcel("T-4", P4, SHARED_ATTACHED);
        attachedParcel("T-5", MOUNTAIN, SHARED_ATTACHED);

        ComplexPriceFileReaderTest.zip(directory.resolve("AL_D167_00_20260101.zip"), ComplexPriceFileReaderTest.HEADER,
                line(P1, "C1", "아파트"),
                line(P2, "C1", "아파트"),
                line(P2, "C1", "아파트"),
                line(P3, "C2", "다세대"),
                // 필지 번호가 없는 줄, 모르는 구분명, 대장에 아파트 호가 없는 필지는 묶는 데 쓰지 않는다
                line("", "C1", "아파트"),
                line(P3, "C1", "기숙사"),
                line(P4, "C1", "아파트"));
    }

    @Test
    void 필지와_주거_형태마다_건물이_한_줄이고_같은_공동주택코드의_필지는_한_건물이다() {
        loader.run(directory, Set.of(SIGUNGU));

        // 1번지의 아파트는 2번지와 한 건물이고 대표 필지는 호가 많은 2번지다. 1번지의 오피스텔은 따로 한 건물이다
        assertThat(buildings()).containsExactly(
                "APT " + P2, "OFFI " + P1, "ROW " + P3, "ROW " + P4, "ROW " + MOUNTAIN);

        Map<String, Object> apartment = building("APT", P2);
        assertThat(apartment)
                .containsEntry("name", "시험단지")
                .containsEntry("sigungu_code", SIGUNGU)
                .containsEntry("legal_dong_code", "00000")
                .containsEntry("legal_dong_name", "시험동")
                .containsEntry("jibun", "2")
                .containsEntry("road_address", SIGUNGU_NAME + " 시험로 1")
                .containsEntry("household_count", 7)
                .containsEntry("dong_count", 3)
                .containsEntry("max_floor", 25)
                .containsEntry("parking_count", 13)
                .containsEntry("floor_area_ratio", new BigDecimal("250.13"))
                .containsEntry("building_coverage_ratio", new BigDecimal("20.00"));
        // 상가동의 사용승인일과 층수는 아파트 건물에 섞이지 않는다
        assertThat(apartment.get("approved_date")).hasToString("2000-01-01");

        // 총괄표제부가 없으면 그 주거 형태의 호가 있는 동의 표제부 건물명을 쓴다
        assertThat(building("OFFI", P1))
                .containsEntry("name", "시험오피스텔")
                .containsEntry("jibun", "1")
                .containsEntry("household_count", 4)
                .containsEntry("dong_count", 1)
                .containsEntry("max_floor", 10)
                .containsEntry("parking_count", 3);

        // 세대당 5대를 넘는 주차대수는 비운다
        assertThat(building("ROW", P3))
                .containsEntry("name", "시험빌라")
                .containsEntry("household_count", 8)
                .containsEntry("parking_count", null);

        assertThat(loader.progress().stopReason()).isEqualTo("끝까지 처리함");
        assertThat(loader.progress().linesRead()).isEqualTo(7);
        assertThat(loader.progress().groupedParcels()).isEqualTo(1);
        assertThat(loader.progress().buildings()).isEqualTo(5);
        assertThat(loader.progress().parcels()).isEqualTo(7);
        assertThat(loader.progress().areaTypes()).isEqualTo(6);
    }

    @Test
    void 건물명이_없으면_이름을_비우고_산_지번에는_산이_붙는다() {
        loader.run(directory, Set.of(SIGUNGU));

        assertThat(building("ROW", P4))
                .containsEntry("name", null)
                .containsEntry("legal_dong_name", "시험동")
                .containsEntry("jibun", "4")
                .containsEntry("household_count", 3)
                .containsEntry("dong_count", 1)
                .containsEntry("max_floor", 2);
        assertThat(building("ROW", MOUNTAIN)).containsEntry("jibun", "산12-3");
    }

    @Test
    void 표제부_이름이_도로명주소_건물명으로_시작하고_더_길면_도로명주소_건물명을_쓰고_아니면_표제부_이름을_쓴다() {
        // 3번지: 표제부 "시험빌라", 도로명주소 "시험 빌라" (빈칸만 다름) → 표제부 이름 그대로
        roadAddress(P3, "시험 빌라");
        // 5번지: 표제부 "오번지아파트 301동", 도로명주소 "오번지 아파트" 두 줄과 "경비실" 한 줄 → 가장 흔한 "오번지 아파트"
        unit(P5, "301동", "02001", "59", 2, "79");
        collectiveTitle("T-5-NAME", P5, "301동", "오번지아파트 301동", SIGUNGU_NAME + " 시험동 5번지", "2005-01-01", 5, null);
        roadAddress(P5, "오번지 아파트");
        roadAddress(P5, "오번지 아파트");
        roadAddress(P5, "경비실");
        // 1번지 오피스텔: 표제부 "시험오피스텔", 도로명주소 "다른이름" → 서로 다른 이름이면 표제부 이름
        roadAddress(P1, "다른이름");

        loader.run(directory, Set.of(SIGUNGU));

        assertThat(building("ROW", P3)).containsEntry("name", "시험빌라");
        assertThat(building("APT", P5)).containsEntry("name", "오번지 아파트");
        assertThat(building("OFFI", P1)).containsEntry("name", "시험오피스텔");
    }

    @Test
    void 출처별_이름을_따로_적고_서로_맞는_이름이_있을_때만_보여_주는_이름이_생긴다() {
        // 3번지: 표제부 "시험빌라", 도로명주소 "시험 빌라" → 맞음
        roadAddress(P3, "시험 빌라");
        // 1번지 오피스텔: 표제부 "시험오피스텔", 도로명주소 "다른이름" → 안 맞음
        roadAddress(P1, "다른이름");

        loader.run(directory, Set.of(SIGUNGU));

        assertThat(building("ROW", P3)).containsEntry("title_name", "시험빌라").containsEntry("road_address_name", "시험 빌라")
                .containsEntry("display_name", "시험빌라");
        assertThat(building("OFFI", P1)).containsEntry("title_name", "시험오피스텔").containsEntry("road_address_name", "다른이름")
                .containsEntry("display_name", null);
        // 4번지: 표제부에 이름이 없고 다른 출처도 없다 → 출처가 없으니 비어 있다
        assertThat(building("ROW", P4)).containsEntry("title_name", null).containsEntry("display_name", null);

        // 실거래 단지명이 표제부 이름을 품으면 그때부터 보인다
        jdbcTemplate.update("update building set trade_name = '시험오피스텔(1-1)' where housing_type = 'OFFI' and pnu = ?", P1);
        assertThat(building("OFFI", P1)).containsEntry("display_name", "시험오피스텔");
    }

    @Test
    void 대장에_이름이_없으면_도로명주소_건물명을_쓰고_총괄표제부_이름이_있으면_그_이름이_먼저다() {
        roadAddress(P4, "사번지빌라");
        roadAddress(P2, "시험아파트 2단지 도로명");
        String recapName = recapTitleName(P2);

        loader.run(directory, Set.of(SIGUNGU));

        assertThat(building("ROW", P4)).containsEntry("name", "사번지빌라");
        assertThat(recapName).isNotBlank();
        assertThat(building("APT", P2)).containsEntry("name", recapName);
    }

    @Test
    void 같은_필지의_일반건축물_표제부는_아파트의_사용승인일과_최고_층수에_섞이지_않는다() {
        // 5번지의 아파트는 동 이름이 비어 있어서, 같은 필지에 남아 있는 동 이름이 빈 옛 일반건축물과 동 이름이 같다
        unit(P5, "", "02001", "84.9", 10, "110");
        collectiveTitle("T-7", P5, "", "시험아파트", SIGUNGU_NAME + " 시험동 5번지", "2005-05-02", 39, null);
        jdbcTemplate.update("""
                insert into register_title (register_key, is_collective, sigungu_code, legal_dong_code, pnu, lot_address,
                                            building_name, dong_name, is_main_building, main_purpose_code,
                                            ground_floor_count, approved_date)
                values ('T-7-G', false, ?, '00000', ?, ?, '옛상가', '', true, '03000', 45, date '1977-06-21')
                """, SIGUNGU, P5, SIGUNGU_NAME + " 시험동 5번지");

        loader.run(directory, Set.of(SIGUNGU));

        Map<String, Object> apartment = building("APT", P5);
        assertThat(apartment)
                .containsEntry("name", "시험아파트")
                .containsEntry("max_floor", 39);
        assertThat(apartment.get("approved_date")).hasToString("2005-05-02");
    }

    @Test
    void 법정동_이름을_찾지_못한_건물은_만들지_않고_수를_센다() {
        loader.run(directory, Set.of(SIGUNGU));

        assertThat(jdbcTemplate.queryForObject("select count(*) from building where pnu = ?", Integer.class, OTHER_DONG))
                .isZero();
        assertThat(loader.progress().buildingsWithoutLegalDongName()).isEqualTo(1);
    }

    @Test
    void 호가_있는_필지와_부속지번이_건물의_필지로_들어간다() {
        loader.run(directory, Set.of(SIGUNGU));

        // 4번지가 적은 부속지번 산 12-3 은 이미 다른 다세대의 필지라서, 8번지는 두 건물이 같이 적어서 들어가지 않는다
        assertThat(jdbcTemplate.queryForList("""
                select p.housing_type || ' ' || p.pnu || ' -> ' || b.pnu
                from building_parcel p join building b on b.id = p.building_id
                where b.sigungu_code = ? order by p.housing_type, p.pnu
                """, String.class, SIGUNGU)).containsExactly(
                "APT " + P1 + " -> " + P2,
                "APT " + P2 + " -> " + P2,
                "APT " + ATTACHED + " -> " + P2,
                "OFFI " + P1 + " -> " + P1,
                "ROW " + P3 + " -> " + P3,
                "ROW " + P4 + " -> " + P4,
                "ROW " + MOUNTAIN + " -> " + MOUNTAIN);
    }

    @Test
    void 평형은_건물의_필지를_모두_모아_전용면적별로_묶는다() {
        loader.run(directory, Set.of(SIGUNGU));

        // 84.9㎡ 는 공급면적이 둘인데 호가 많은 쪽을 쓴다. 공급면적이 전용면적보다 크지 않으면 비운다
        assertThat(jdbcTemplate.queryForList("""
                select b.housing_type || ' ' || t.exclusive_area || ' ' || coalesce(t.supply_area::text, '없음') || ' ' || t.household_count
                from building_area_type t join building b on b.id = t.building_id
                where b.sigungu_code = ? order by b.housing_type, t.exclusive_area
                """, String.class, SIGUNGU)).containsExactly(
                "APT 59.50 79.00 2",
                "APT 84.90 106.00 5",
                "OFFI 20.50 없음 4",
                "ROW 40.00 50.00 3",
                "ROW 41.00 51.00 1",
                "ROW 45.00 60.00 8");
    }

    @Test
    void 다시_돌려도_건물_번호와_평형_번호가_그대로다() {
        loader.run(directory, Set.of(SIGUNGU));
        List<Map<String, Object>> first = idsByBuilding();
        List<Long> firstAreaTypeIds = areaTypeIds();

        loader.run(directory, Set.of(SIGUNGU));

        assertThat(idsByBuilding()).isEqualTo(first);
        assertThat(first).hasSize(5);
        assertThat(areaTypeIds()).isEqualTo(firstAreaTypeIds);
        assertThat(jdbcTemplate.queryForObject("""
                select count(*) from building_parcel p join building b on b.id = p.building_id where b.sigungu_code = ?
                """, Integer.class, SIGUNGU)).isEqualTo(7);
        assertThat(jdbcTemplate.queryForObject("""
                select count(*) from building_area_type t join building b on b.id = t.building_id where b.sigungu_code = ?
                """, Integer.class, SIGUNGU)).isEqualTo(6);
    }

    @Test
    void 대장에서_사라진_건물은_필지와_평형까지_지워진다() {
        loader.run(directory, Set.of(SIGUNGU));
        Long rowHouseId = jdbcTemplate.queryForObject(
                "select id from building where housing_type = 'ROW' and pnu = ?", Long.class, P3);

        jdbcTemplate.update("delete from register_unit_area where pnu = ?", P3);
        loader.run(directory, Set.of(SIGUNGU));

        assertThat(buildings()).containsExactly("APT " + P2, "OFFI " + P1, "ROW " + P4, "ROW " + MOUNTAIN);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from building_parcel where building_id = ?", Integer.class, rowHouseId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from building_area_type where building_id = ?", Integer.class, rowHouseId)).isZero();
    }

    @Test
    void 말소된_호가_있는_필지와_주거_형태마다_헐린_건물이_따로_생기고_서_있는_건물은_그대로다() {
        loader.run(directory, Set.of(SIGUNGU));
        List<Map<String, Object>> standing = idsByBuilding();
        // 3번지에는 지금 다세대 8호가 있다. 그 자리에 있다가 헐린 다세대 3호와, 건물이 없는 5번지의 헐린 아파트를 더한다
        jdbcTemplate.update("""
                insert into register_unit_area (sigungu_code, pnu, dong_name, main_purpose_code, main_purpose_name,
                                                exclusive_area, unit_count, supply_area, closed_date)
                values (?, ?, '', '02003', '', 33, 2, 44, date '2022-01-01'),
                       (?, ?, 'A동', '02003', '', 36.004, 1, 48, date '2023-04-05'),
                       (?, ?, 'A동', '03001', '', 50, 1, 50, date '2023-04-05'),
                       (?, ?, '', '02001', '', 59.5, 4, 79, date '2021-06-07')
                """, SIGUNGU, P3, SIGUNGU, P3, SIGUNGU, P3, SIGUNGU, P5);

        loader.run(directory, Set.of(SIGUNGU));
        List<String> first = closedBuildings();
        loader.run(directory, Set.of(SIGUNGU));

        assertThat(idsByBuilding()).isEqualTo(standing);
        assertThat(closedBuildings()).isEqualTo(first);
        assertThat(jdbcTemplate.queryForList("""
                select c.housing_type || ' ' || c.pnu || ' ' || c.closed_date || ' ' || c.household_count || ' '
                       || (select string_agg(t.exclusive_area::text, ',' order by t.exclusive_area)
                           from closed_building_area_type t where t.closed_building_id = c.id)
                from closed_building c where left(c.pnu, 5) = ? order by c.pnu
                """, String.class, SIGUNGU)).containsExactly(
                "ROW " + P3 + " 2023-04-05 3 33.00,36.00",
                "APT " + P5 + " 2021-06-07 4 59.50");

        jdbcTemplate.update("delete from register_unit_area where pnu = ? and closed_date is not null", P5);
        loader.run(directory, Set.of(SIGUNGU));

        assertThat(closedBuildings()).containsExactly(first.get(0));
    }

    @Test
    void 폴더에_파일이_없으면_예외() {
        assertThatThrownBy(() -> loader.start(directory.resolve("없는 폴더")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("파일이 없습니다");
    }

    private List<String> buildings() {
        return jdbcTemplate.queryForList(
                "select housing_type || ' ' || pnu from building where sigungu_code = ? order by housing_type, pnu",
                String.class, SIGUNGU);
    }

    private Map<String, Object> building(String housingType, String pnu) {
        return jdbcTemplate.queryForMap("select * from building where housing_type = ? and pnu = ?", housingType, pnu);
    }

    /** 헐린 건물의 번호와 필지. 다시 적재해도 번호가 그대로인지 볼 때 쓴다. */
    private List<String> closedBuildings() {
        return jdbcTemplate.queryForList(
                "select id || ' ' || pnu from closed_building where left(pnu, 5) = ? order by pnu", String.class, SIGUNGU);
    }

    private List<Map<String, Object>> idsByBuilding() {
        return jdbcTemplate.queryForList(
                "select housing_type, pnu, id from building where sigungu_code = ? order by housing_type, pnu", SIGUNGU);
    }

    private List<Long> areaTypeIds() {
        return jdbcTemplate.queryForList("""
                select t.id from building_area_type t join building b on b.id = t.building_id
                where b.sigungu_code = ? order by b.housing_type, b.pnu, t.exclusive_area
                """, Long.class, SIGUNGU);
    }

    /** 전유부 묶음 한 줄. */
    private void unit(String pnu, String dongName, String purposeCode, String exclusiveArea, int unitCount,
                      String supplyArea) {
        jdbcTemplate.update("""
                insert into register_unit_area (sigungu_code, pnu, dong_name, main_purpose_code, main_purpose_name,
                                                exclusive_area, unit_count, supply_area)
                values (?, ?, ?, ?, '', cast(? as numeric), ?, cast(? as numeric))
                """, SIGUNGU, pnu, dongName, purposeCode, exclusiveArea, unitCount, supplyArea);
    }

    /** 대장 한 줄이 적은 부속지번 하나. */
    private void attachedParcel(String registerKey, String pnu, String attachedPnu) {
        jdbcTemplate.update("""
                insert into register_attached_parcel (register_key, sigungu_code, pnu, attached_pnu)
                values (?, ?, ?, ?)
                """, registerKey, SIGUNGU, pnu, attachedPnu);
    }

    /** 도로명주소 건물DB 의 한 줄. 시군구용 건물명만 적는다. */
    private void roadAddress(String pnu, String sigunguBuildingName) {
        jdbcTemplate.update("""
                insert into road_address_building (building_management_number, sigungu_code, pnu, sigungu_building_name, is_apartment_house)
                values (?, ?, ?, ?, true)
                """, pnu + "000001", SIGUNGU, pnu, sigunguBuildingName);
    }

    /** 그 필지의 총괄표제부 이름. */
    private String recapTitleName(String pnu) {
        return jdbcTemplate.queryForObject("select max(building_name) from register_recap_title where pnu = ?", String.class, pnu);
    }

    /** 집합건축물의 표제부 한 줄 (동 하나). 법정동은 필지 번호에서 읽는다. */
    private void collectiveTitle(String key, String pnu, String dongName, String buildingName, String lotAddress,
                                 String approvedDate, int groundFloorCount, Integer parkingCount) {
        jdbcTemplate.update("""
                insert into register_title (register_key, is_collective, sigungu_code, legal_dong_code, pnu, lot_address,
                                            road_address, building_name, dong_name, is_main_building, main_purpose_code,
                                            ground_floor_count, parking_count, approved_date)
                values (?, true, ?, ?, ?, ?, ?, ?, ?, true, '02000', ?, ?, cast(? as date))
                """, key, SIGUNGU, pnu.substring(5, 10), pnu, lotAddress, SIGUNGU_NAME + " 시험로 1", buildingName, dongName,
                groundFloorCount, parkingCount, approvedDate);
    }
}

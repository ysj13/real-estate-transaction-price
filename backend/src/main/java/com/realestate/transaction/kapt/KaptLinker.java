package com.realestate.transaction.kapt;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * K-apt 단지를 건물과 연결하고, 건물에 비어 있는 항목을 K-apt 값으로 채운다. 여러 번 돌려도 결과가 같다.
 * <p>
 * 연결: 같은 법정동에서 지번이 같거나 도로명 주소가 같은 건물이 정확히 하나이고, 그 건물에 붙는 K-apt 단지도 하나일 때만 연결한다.
 * 한 지번에 건물이 둘 이상이거나(예: 한 필지의 두 단지) K-apt 단지가 둘 이상이면(예: 분양·임대로 나뉜 단지)
 * 어느 쪽 값인지 알 수 없어 연결하지 않는다.
 * <p>
 * 채움: 세대수·동수·주차대수·사용승인일이 비어 있을 때만 넣고 출처를 KAPT 로 적는다.
 * 건축물대장이나 평형별 세대수 합으로 이미 채운 값은 건드리지 않는다.
 * K-apt 로 채웠던 값은 K-apt 값이 바뀌면 따라 바꾼다.
 * <p>
 * K-apt 값은 자료실 파일({@link KaptFileLoader})의 값을 먼저 쓰고, 파일에 없으면 API 로 받은 값을 쓴다.
 * API 의 세대수는 세대수(kaptdaCnt)가 아니라 호수(hoCnt)를 쓴다. 대장 세대수가 있는 단지 224개와 견줘 보니
 * 호수는 180개(80%)가 대장과 같았고 세대수는 85개(38%)만 같았다 (2026-12-22 확인. 예: 창동삼성은 세대수 3,336, 호수 1,668).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KaptLinker {

    static final String SOURCE = "KAPT";
    private static final int MAX_PARKING_PER_HOUSEHOLD = 5;

    private final JdbcTemplate jdbcTemplate;

    /**
     * @param linked        이번에 새로 연결한 단지 수
     * @param ambiguous     건물이나 K-apt 단지가 둘 이상 걸려 연결하지 않은 K-apt 단지 수
     * @param unmatched     주소가 같은 건물이 없는 K-apt 단지 수
     * @param households    세대수를 채운 건물 수
     * @param dongs         동수를 채운 건물 수
     * @param parkings      주차대수를 채운 건물 수
     * @param approvedDates 사용승인일을 채운 건물 수
     */
    public record Result(int linked, int ambiguous, int unmatched, int households, int dongs, int parkings,
                         int approvedDates) {
    }

    private record BuildingRow(long id, String jibun, String roadAddress) {
    }

    private record KaptRow(String kaptCode, String legalDongCode, String jibun, String roadAddress) {
    }

    @Transactional
    public Result link() {
        int linked = linkByCode();
        int[] byAddress = linkByAddress();
        linked += byAddress[0];
        jdbcTemplate.update("""
                update building b set kapt_code = k.kapt_code
                from kapt_complex k
                where k.building_id = b.id and b.kapt_code is null
                  and not exists (select 1 from building other where other.kapt_code = k.kapt_code)
                """);

        int households = fill("household_count", positive("file_household_count", "ho_count"), "true");
        int dongs = fill("dong_count", positive("file_dong_count", "dong_count"), "true");
        String parking = positive("file_parking_count", "parking_count");
        int parkings = fill("parking_count", parking, "(b.household_count is null or " + parking
                + " <= b.household_count::bigint * " + MAX_PARKING_PER_HOUSEHOLD + ")");
        int approvedDates = fill("approved_date", "coalesce(k.file_approved_date, k.approved_date)", "true");
        Result result = new Result(linked, byAddress[1], byAddress[2], households, dongs, parkings, approvedDates);
        log.info("K-apt 연결: {}", result);
        return result;
    }

    /** 건물에 이미 적혀 있는 K-apt 단지코드로 연결한다. */
    private int linkByCode() {
        return jdbcTemplate.update("""
                update kapt_complex k set building_id = b.id
                from building b
                where b.kapt_code = k.kapt_code and k.building_id is null
                  and not exists (select 1 from kapt_complex other where other.building_id = b.id)
                """);
    }

    /** @return {연결한 수, 둘 이상 걸려 건너뛴 수, 맞는 건물이 없는 수} */
    private int[] linkByAddress() {
        Map<String, List<BuildingRow>> buildingsByDong = new HashMap<>();
        jdbcTemplate.query("""
                select b.id, b.sigungu_code || b.legal_dong_code as dong, b.jibun, b.road_address
                from building b
                where b.kapt_code is null
                  and not exists (select 1 from kapt_complex k where k.building_id = b.id)
                """, rs -> {
            buildingsByDong.computeIfAbsent(rs.getString("dong"), key -> new ArrayList<>())
                    .add(new BuildingRow(rs.getLong("id"), rs.getString("jibun"), normalize(rs.getString("road_address"))));
        });
        List<KaptRow> kapts = jdbcTemplate.query("""
                select kapt_code, legal_dong_code, jibun, road_address
                from kapt_complex
                where (jibun is not null or road_address is not null) and building_id is null
                order by kapt_code
                """, (rs, rowNum) -> new KaptRow(rs.getString("kapt_code"), rs.getString("legal_dong_code"),
                rs.getString("jibun"), normalize(rs.getString("road_address"))));

        int ambiguous = 0;
        int unmatched = 0;
        Map<Long, List<String>> kaptsByBuilding = new HashMap<>();
        for (KaptRow kapt : kapts) {
            List<Long> matches = new ArrayList<>();
            for (BuildingRow building : buildingsByDong.getOrDefault(kapt.legalDongCode(), List.of())) {
                if (sameAddress(kapt, building)) {
                    matches.add(building.id());
                }
            }
            if (matches.isEmpty()) {
                unmatched++;
            } else if (matches.size() > 1) {
                ambiguous++;
            } else {
                kaptsByBuilding.computeIfAbsent(matches.get(0), key -> new ArrayList<>()).add(kapt.kaptCode());
            }
        }

        List<Object[]> links = new ArrayList<>();
        for (Map.Entry<Long, List<String>> entry : kaptsByBuilding.entrySet()) {
            if (entry.getValue().size() > 1) {
                ambiguous += entry.getValue().size();
            } else {
                links.add(new Object[] {entry.getKey(), entry.getValue().get(0)});
            }
        }
        jdbcTemplate.batchUpdate("update kapt_complex set building_id = ? where kapt_code = ?", links);
        return new int[] {links.size(), ambiguous, unmatched};
    }

    static boolean sameAddress(String kaptJibun, String kaptRoad, String buildingJibun, String buildingRoad) {
        if (kaptJibun != null && kaptJibun.equals(buildingJibun)) {
            return true;
        }
        // K-apt 도로명 주소는 시도부터 적혀 있어("서울특별시 강남구 개포로 310") 건물 쪽 주소("개포로 310")로 끝나는지 본다.
        return kaptRoad != null && buildingRoad != null && !buildingRoad.isEmpty()
                && (kaptRoad.equals(buildingRoad) || kaptRoad.endsWith(" " + buildingRoad));
    }

    private static boolean sameAddress(KaptRow kapt, BuildingRow building) {
        return sameAddress(kapt.jibun(), kapt.roadAddress(), building.jibun(), building.roadAddress());
    }

    static String normalize(String address) {
        return address == null ? null : address.strip().replaceAll("\\s+", " ");
    }

    /** 파일 값이 0보다 크면 그 값, 아니면 0보다 큰 API 값, 둘 다 아니면 null 이 되는 SQL 식 */
    private static String positive(String fileColumn, String apiColumn) {
        return "coalesce(nullif(greatest(k." + fileColumn + ", 0), 0), nullif(greatest(k." + apiColumn + ", 0), 0))";
    }

    /**
     * 건물의 항목 하나를 K-apt 값으로 채우고 출처를 적는다.
     * 비어 있거나, 전에 K-apt 로 채운 값이 지금 K-apt 값과 다를 때만 바꾼다.
     *
     * @param value kapt_complex(k) 에서 값을 꺼내는 SQL 식
     */
    private int fill(String column, String value, String condition) {
        return jdbcTemplate.update("update building b set " + column + " = " + value + ", " + column + "_source = ?"
                + " from kapt_complex k"
                + " where k.building_id = b.id and " + value + " is not null"
                + " and (b." + column + " is null or (b." + column + "_source = ? and b." + column + " <> " + value + "))"
                + " and " + condition,
                SOURCE, SOURCE);
    }
}

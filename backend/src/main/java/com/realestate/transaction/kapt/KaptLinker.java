package com.realestate.transaction.kapt;

import com.realestate.transaction.service.BuildingInfoResolver;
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
 * K-apt 단지를 건물과 연결한다 (kapt_complex.building_id). 여러 번 돌려도 결과가 같고, 이미 한 연결은 바꾸지 않는다.
 * <p>
 * 같은 법정동에서 지번이 같거나 도로명 주소가 같은 건물이 정확히 하나이고, 그 건물에 붙는 K-apt 단지도 하나일 때만 연결한다.
 * 한 지번에 건물이 둘 이상이거나(예: 한 필지의 두 단지) K-apt 단지가 둘 이상이면(예: 분양·임대로 나뉜 단지)
 * 어느 쪽 값인지 알 수 없어 연결하지 않는다.
 * <p>
 * building 은 고치지 않는다. 끝나면 {@link BuildingInfoResolver} 가 연결된 K-apt 값까지 넣어 다시 계산한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KaptLinker {

    private final JdbcTemplate jdbcTemplate;
    private final BuildingInfoResolver buildingInfoResolver;

    /**
     * @param linked    이번에 새로 연결한 단지 수
     * @param ambiguous 건물이나 K-apt 단지가 둘 이상 걸려 연결하지 않은 K-apt 단지 수
     * @param unmatched 주소가 같은 건물이 없는 K-apt 단지 수
     * @param changed   연결한 뒤 기본정보가 바뀐 건물 수
     */
    public record Result(int linked, int ambiguous, int unmatched, int changed) {
    }

    private record BuildingRow(long id, String jibun, String roadAddress) {
    }

    private record KaptRow(String kaptCode, String legalDongCode, String jibun, String roadAddress) {
    }

    @Transactional
    public Result link() {
        Map<String, List<BuildingRow>> buildingsByDong = new HashMap<>();
        jdbcTemplate.query("""
                select b.id, b.sigungu_code || b.legal_dong_code as dong, b.jibun, b.road_address
                from building b
                where not exists (select 1 from kapt_complex k where k.building_id = b.id)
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
                if (sameAddress(kapt.jibun(), kapt.roadAddress(), building.jibun(), building.roadAddress())) {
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
        Result result = new Result(links.size(), ambiguous, unmatched, buildingInfoResolver.resolve());
        log.info("K-apt 연결: {}", result);
        return result;
    }

    static boolean sameAddress(String kaptJibun, String kaptRoad, String buildingJibun, String buildingRoad) {
        if (kaptJibun != null && kaptJibun.equals(buildingJibun)) {
            return true;
        }
        // K-apt 도로명 주소는 시도부터 적혀 있어("서울특별시 강남구 개포로 310") 건물 쪽 주소("개포로 310")로 끝나는지 본다.
        return kaptRoad != null && buildingRoad != null && !buildingRoad.isEmpty()
                && (kaptRoad.equals(buildingRoad) || kaptRoad.endsWith(" " + buildingRoad));
    }

    static String normalize(String address) {
        return address == null ? null : address.strip().replaceAll("\\s+", " ");
    }
}

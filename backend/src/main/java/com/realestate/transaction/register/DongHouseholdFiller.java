package com.realestate.transaction.register;

import com.realestate.transaction.register.RegisterRows.Title;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 한 필지를 여러 단지가 같이 쓸 때, 대장 표제부의 동별 세대수를 단지별로 나눠 세대수를 채운다.
 * <p>
 * 실거래 자료는 단지를 잘게 나누는데(예: 한일타운대림·쌍용·우성·태영) 대장과 K-apt 는 필지 하나로 본다.
 * 그래서 {@link BuildingRegisterLoader} 는 이런 단지를 건너뛰고, K-apt 값은 전체 합이라 넣을 수 없다.
 * 거래에는 동 번호가 적혀 있으므로, 단지마다 거래된 동을 모아 그 동들의 세대수를 더한다.
 * <p>
 * 정확히 나눠질 때만 채운다: 필지의 모든 동(세대수가 있는 동)이 그 필지의 단지 중 정확히 하나에서만 거래됐어야 한다.
 * 거래가 없는 동이 하나라도 있으면 그 필지는 통째로 건너뛴다 (그 동이 어느 단지 것인지 알 수 없다).
 * <p>
 * 세대수가 비어 있거나 전에 이 기능으로 채운 단지만 바꾸고 출처를 REGISTER_DONG 으로 적는다. 여러 번 돌려도 결과가 같다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DongHouseholdFiller {

    static final String SOURCE = "REGISTER_DONG";

    private final JdbcTemplate jdbcTemplate;

    /**
     * @param sharedParcels 여러 단지가 같이 쓰고, 세대수가 빈 단지가 있는 필지 수
     * @param exactParcels  정확히 나눠진 필지 수
     * @param filled        세대수를 채운(또는 고친) 단지 수
     */
    public record Result(int sharedParcels, int exactParcels, int filled) {
    }

    /**
     * @param directory 대장 파일(title.zip)이 있는 폴더
     * @throws IllegalArgumentException 폴더에 파일이 없을 때
     */
    public Result fill(Path directory) {
        Path file = directory.resolve(BuildingRegisterLoader.TITLE_FILE);
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("파일이 없습니다: " + file);
        }
        // 필지 → 그 필지를 대표 지번으로 쓰는 단지들. 둘 이상이고 채울 단지가 있는 필지만 남긴다
        Map<String, List<Long>> buildingsByPnu = new HashMap<>();
        Set<Long> fillable = new HashSet<>();
        jdbcTemplate.query("""
                select a.pnu, b.id, (b.household_count is null or b.household_count_source = ?) as fillable
                from building_address a join building b on b.id = a.building_id
                where a.is_main and a.pnu is not null
                """, rs -> {
            buildingsByPnu.computeIfAbsent(rs.getString("pnu"), key -> new ArrayList<>()).add(rs.getLong("id"));
            if (rs.getBoolean("fillable")) {
                fillable.add(rs.getLong("id"));
            }
        }, SOURCE);
        buildingsByPnu.values().removeIf(ids -> ids.size() < 2 || ids.stream().noneMatch(fillable::contains));

        Map<Long, Set<String>> dongsByBuilding = new HashMap<>();
        buildingsByPnu.values().forEach(ids -> ids.forEach(id -> dongsByBuilding.put(id, new HashSet<>())));
        jdbcTemplate.query("""
                select distinct building_id, dong from sale_transaction where dong is not null and trim(dong) <> ''
                """, rs -> {
            Set<String> dongs = dongsByBuilding.get(rs.getLong("building_id"));
            if (dongs != null) {
                dongs.add(normalize(rs.getString("dong")));
            }
        });

        Map<String, List<Title>> titles = new HashMap<>();
        RegisterFileReader.readEach(file, columns -> {
            Title row = Title.parse(columns);
            if (row != null && buildingsByPnu.containsKey(row.pnu())) {
                titles.computeIfAbsent(row.pnu(), key -> new ArrayList<>()).add(row);
            }
            return true;
        });

        List<Object[]> updates = new ArrayList<>();
        int exact = 0;
        for (Map.Entry<String, List<Long>> entry : buildingsByPnu.entrySet()) {
            Map<Long, Set<String>> dongs = new HashMap<>();
            entry.getValue().forEach(id -> dongs.put(id, dongsByBuilding.get(id)));
            Map<Long, Integer> households = split(titles.getOrDefault(entry.getKey(), List.of()), dongs);
            if (households.isEmpty()) {
                continue;
            }
            exact++;
            households.forEach((id, count) -> {
                if (fillable.contains(id)) {
                    updates.add(new Object[] {count, SOURCE, id, SOURCE, count});
                }
            });
        }
        int filled = 0;
        for (int count : jdbcTemplate.batchUpdate("""
                update building set household_count = ?, household_count_source = ?
                where id = ? and (household_count is null or (household_count_source = ? and household_count <> ?))
                """, updates)) {
            filled += Math.max(count, 0);
        }
        Result result = new Result(buildingsByPnu.size(), exact, filled);
        log.info("동별 세대수 채움: {}", result);
        return result;
    }

    /**
     * 필지의 동별 세대수를 단지별로 나눈다.
     *
     * @param titles          그 필지의 표제부 줄
     * @param dongsByBuilding 단지 → 거래된 동 이름({@link #normalize} 한 것)
     * @return 단지 → 세대수. 정확히 나눠지지 않으면 빈 맵
     */
    static Map<Long, Integer> split(List<Title> titles, Map<Long, Set<String>> dongsByBuilding) {
        Map<String, Integer> householdsByDong = new HashMap<>();
        for (Title title : titles) {
            if (title.householdCount() > 0) {
                householdsByDong.merge(normalize(title.dongName()), title.householdCount(), Integer::sum);
            }
        }
        if (householdsByDong.isEmpty()) {
            return Map.of();
        }
        Map<String, Long> owner = new HashMap<>();
        Set<String> contested = new HashSet<>();
        dongsByBuilding.forEach((id, dongs) -> {
            for (String dong : dongs) {
                if (householdsByDong.containsKey(dong) && owner.put(dong, id) != null) {
                    contested.add(dong);
                }
            }
        });
        if (!contested.isEmpty() || !owner.keySet().equals(householdsByDong.keySet())) {
            return Map.of();
        }
        Map<Long, Integer> result = new HashMap<>();
        owner.forEach((dong, id) -> result.merge(id, householdsByDong.get(dong), Integer::sum));
        // 대장에 맞는 동이 하나도 없는 단지가 있으면, 그 단지 몫이 다른 단지에 들어갔을 수 있다
        return result.keySet().equals(dongsByBuilding.keySet()) ? result : Map.of();
    }

    /** "제101동", "101 동", "0101" → "101". 대장과 거래의 동 이름을 같은 꼴로 맞춘다. */
    static String normalize(String dong) {
        String name = dong.replaceAll("\\s", "");
        if (name.startsWith("제") && name.length() > 1) {
            name = name.substring(1);
        }
        if (name.endsWith("동") && name.length() > 1) {
            name = name.substring(0, name.length() - 1);
        }
        String trimmed = name.replaceFirst("^0+", "");
        return trimmed.isEmpty() ? name : trimmed;
    }
}

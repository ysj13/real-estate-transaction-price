package com.realestate.transaction.register;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/** 단지의 대표 지번(building_address.is_main)으로 대장 줄을 단지와 잇는 데 쓰는 표. */
final class MainParcels {

    private MainParcels() {
    }

    /** @return PNU → 그 필지를 대표 지번으로 쓰는 단지들 */
    static Map<String, List<Long>> buildingsByPnu(JdbcTemplate jdbcTemplate) {
        Map<String, List<Long>> result = new HashMap<>();
        jdbcTemplate.query("select building_id, pnu from building_address where is_main and pnu is not null",
                rs -> {
                    result.computeIfAbsent(rs.getString("pnu"), key -> new ArrayList<>()).add(rs.getLong("building_id"));
                });
        return result;
    }

    /**
     * @return PNU → 단지. 같은 PNU 를 여러 단지가 쓰는 필지는 뺀다 (대장 줄이 어느 단지 것인지 가릴 수 없다)
     */
    static Map<String, Long> unsharedBuildingByPnu(JdbcTemplate jdbcTemplate) {
        Map<String, Long> result = new HashMap<>();
        buildingsByPnu(jdbcTemplate).forEach((pnu, ids) -> {
            if (ids.size() == 1) {
                result.put(pnu, ids.getFirst());
            }
        });
        return result;
    }
}

package com.realestate.transaction.service;

import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.dto.SearchResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 단지와 지역을 이름으로 찾는다.
 * <ul>
 *   <li>띄어쓰기와 대소문자를 무시하고, 이름 어디에든 검색어가 들어 있으면 찾는다.</li>
 *   <li>이름이 검색어로 시작하는 것을 먼저 (지역은 "성남시 분당구"의 "분당"처럼 띄어 쓴 뒤 낱말이 검색어로 시작해도 같다), 그 안에서는 큰 것(단지는 세대수, 지역은 단지 수)을 먼저 보여 준다.</li>
 *   <li>좌표가 있는 단지만 대상이다. 지역도 좌표가 있는 단지가 하나라도 있는 곳만 나온다.</li>
 * </ul>
 * 단지가 2만 개 아래라 색인 없이 전부 훑는다. 전국으로 늘려 느려지면 그때 색인을 만든다.
 */
@Service
@RequiredArgsConstructor
public class SearchService {

    static final int MAX_REGIONS = 5;
    static final int MAX_BUILDINGS = 10;

    private final JdbcTemplate jdbcTemplate;

    public SearchResponse search(String query) {
        String word = query == null ? "" : query.replaceAll("\\s+", "");
        if (word.isEmpty()) {
            return new SearchResponse(List.of(), List.of());
        }
        // like 의 특수 문자를 글자 그대로 찾게 한다
        String escaped = word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        String contains = "%" + escaped + "%";
        String startsWith = escaped + "%";

        List<SearchResponse.Region> regions = jdbcTemplate.query("""
                with dong as (
                    select b.sigungu_code, min(t.name) as sigungu_name, b.legal_dong_code,
                           min(b.legal_dong_name) as legal_dong_name,
                           count(*) as building_count, sum(m.latitude) as latitude_sum, sum(m.longitude) as longitude_sum
                    from building b
                    join building_map m on m.building_id = b.id
                    left join collection_target t on t.sigungu_code = b.sigungu_code
                    group by b.sigungu_code, b.legal_dong_code
                ), region as (
                    select 'DONG' as unit, sigungu_code || legal_dong_code as code, legal_dong_name as name,
                           sigungu_name as parent_name, building_count,
                           latitude_sum / building_count as latitude, longitude_sum / building_count as longitude
                    from dong
                    union all
                    select 'SIGUNGU', sigungu_code,
                           coalesce(substr(min(sigungu_name), strpos(min(sigungu_name), ' ') + 1), sigungu_code),
                           nullif(split_part(min(sigungu_name), ' ', 1), ''), sum(building_count),
                           sum(latitude_sum) / sum(building_count), sum(longitude_sum) / sum(building_count)
                    from dong
                    group by sigungu_code
                )
                select unit, code, name, parent_name, round(latitude, 6) as latitude, round(longitude, 6) as longitude
                from region
                where replace(name, ' ', '') ilike ?
                order by (replace(name, ' ', '') ilike ? or name ilike ?) desc, (unit = 'SIGUNGU') desc, building_count desc, code
                limit ?
                """,
                (rs, rowNum) -> new SearchResponse.Region(RegionUnit.valueOf(rs.getString("unit")), rs.getString("code"),
                        rs.getString("name"), rs.getString("parent_name"), rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude")),
                contains, startsWith, "% " + startsWith, MAX_REGIONS);

        List<SearchResponse.Building> buildings = jdbcTemplate.query("""
                select b.id, b.name, t.name as region_name, b.legal_dong_name, m.latitude, m.longitude, b.household_count
                from building b
                join building_map m on m.building_id = b.id
                left join collection_target t on t.sigungu_code = b.sigungu_code
                where replace(b.name, ' ', '') ilike ?
                order by (replace(b.name, ' ', '') ilike ?) desc, b.household_count desc nulls last, b.name, b.id
                limit ?
                """,
                (rs, rowNum) -> new SearchResponse.Building(rs.getLong("id"), rs.getString("name"), rs.getString("region_name"),
                        rs.getString("legal_dong_name"), rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"),
                        (Integer) rs.getObject("household_count")),
                contains, startsWith, MAX_BUILDINGS);

        return new SearchResponse(regions, buildings);
    }
}

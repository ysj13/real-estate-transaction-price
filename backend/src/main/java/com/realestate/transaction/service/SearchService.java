package com.realestate.transaction.service;

import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.dto.SearchResponse;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 건물과 지역을 이름으로 찾는다.
 * <ul>
 *   <li>띄어쓰기와 대소문자를 무시하고, 이름 어디에든 검색어가 들어 있으면 찾는다. 이름이 없는 건물은 나오지 않는다.</li>
 *   <li>이름이 검색어로 시작하는 것을 먼저 (지역은 "성남시 분당구"의 "분당"처럼 띄어 쓴 뒤 낱말이 검색어로 시작해도 같다), 그 안에서는 큰 것(건물은 세대수, 지역은 건물 수)을 먼저 보여 준다.</li>
 *   <li>요청한 주거 형태들의 좌표가 있는 건물만 대상이다. 지역도 그런 건물이 하나라도 있는 곳만 나온다.</li>
 * </ul>
 * 색인 없이 그 주거 형태들의 건물을 전부 훑는다. 느려지면 그때 색인을 만든다.
 */
@Service
@RequiredArgsConstructor
public class SearchService {

    static final int MAX_REGIONS = 5;
    static final int MAX_BUILDINGS = 10;

    private final JdbcTemplate jdbcTemplate;

    public SearchResponse search(String query, Set<HousingType> housingTypes) {
        String word = query == null ? "" : query.replaceAll("\\s+", "");
        if (word.isEmpty()) {
            return new SearchResponse(List.of(), List.of());
        }
        // like 의 특수 문자를 글자 그대로 찾게 한다
        String escaped = word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        String contains = "%" + escaped + "%";
        String startsWith = escaped + "%";
        // 주거 형태 여러 개는 쉼표로 이은 글자 하나로 넘겨 SQL 에서 배열로 푼다
        String types = String.join(",", HousingType.names(housingTypes));

        // dong 은 BuildingRepository.findDongAggregates 와 같은 집계다. 검색에 나오는 지역과 지도의 지역 요약이 같아야 하므로
        // 조건을 바꾸면 두 곳을 같이 바꾼다. 시군구 이름에서 시도를 떼는 규칙도 지역 요약 쪽(RegionSummaryService)과 같다.
        List<SearchResponse.Region> regions = jdbcTemplate.query("""
                with dong as (
                    select b.sigungu_code, min(t.name) as sigungu_name, b.legal_dong_code,
                           min(b.legal_dong_name) as legal_dong_name,
                           count(*) as building_count, sum(b.latitude) as latitude_sum, sum(b.longitude) as longitude_sum
                    from building b
                    left join collection_target t on t.sigungu_code = b.sigungu_code
                    where b.housing_type = any(string_to_array(?, ',')) and b.latitude is not null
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
                types, contains, startsWith, "% " + startsWith, MAX_REGIONS);

        List<SearchResponse.Building> buildings = jdbcTemplate.query("""
                select b.id, b.name, t.name as region_name, b.legal_dong_name
                from building b
                left join collection_target t on t.sigungu_code = b.sigungu_code
                where b.housing_type = any(string_to_array(?, ',')) and b.latitude is not null and replace(b.name, ' ', '') ilike ?
                order by (replace(b.name, ' ', '') ilike ?) desc, b.household_count desc nulls last, b.name, b.id
                limit ?
                """,
                (rs, rowNum) -> new SearchResponse.Building(rs.getLong("id"), rs.getString("name"), rs.getString("region_name"),
                        rs.getString("legal_dong_name")),
                types, contains, startsWith, MAX_BUILDINGS);

        return new SearchResponse(regions, buildings);
    }
}

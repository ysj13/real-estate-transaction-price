package com.realestate.transaction.service;

import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.dto.SearchResponse;
import com.realestate.transaction.repository.BuildingRepository;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 건물과 지역을 이름으로 찾는다.
 * <ul>
 *   <li>띄어쓰기와 대소문자를 무시하고, 이름 어디에든 검색어가 들어 있으면 찾는다. 이름이 없는 건물은 나오지 않는다.</li>
 *   <li>이름이 검색어로 시작하는 것을 먼저 (지역은 "성남시 분당구"의 "분당"처럼 띄어 쓴 뒤 낱말이 검색어로 시작해도 같다), 그 안에서는 큰 것(건물은 세대수, 지역은 건물 수)을 먼저 보여 준다.</li>
 *   <li>요청한 주거 형태들의 좌표가 있는 건물만 대상이다. 지역도 그런 건물이 하나라도 있는 곳만 나온다.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SearchService {

    static final int MAX_REGIONS = 5;
    static final int MAX_BUILDINGS = 10;

    private final BuildingRepository buildingRepository;

    public SearchResponse search(String query, Set<HousingType> housingTypes) {
        String word = query == null ? "" : query.replaceAll("\\s+", "");
        if (word.isEmpty()) {
            return new SearchResponse(List.of(), List.of());
        }
        // like 의 특수 문자를 글자 그대로 찾게 한다
        String escaped = word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        String contains = "%" + escaped + "%";
        String startsWith = escaped + "%";
        Set<String> types = HousingType.names(housingTypes);

        List<SearchResponse.Region> regions = buildingRepository
                .searchRegions(types, contains, startsWith, "% " + startsWith, MAX_REGIONS)
                .stream()
                .map(row -> new SearchResponse.Region(RegionUnit.valueOf(row.getUnit()), row.getCode(), row.getName(),
                        row.getParentName(), row.getLatitude(), row.getLongitude()))
                .toList();
        List<SearchResponse.Building> buildings = buildingRepository
                .searchBuildings(types, contains, startsWith, MAX_BUILDINGS)
                .stream()
                .map(row -> new SearchResponse.Building(row.getId(), row.getName(), row.getRegionName(), row.getLegalDongName()))
                .toList();

        return new SearchResponse(regions, buildings);
    }
}

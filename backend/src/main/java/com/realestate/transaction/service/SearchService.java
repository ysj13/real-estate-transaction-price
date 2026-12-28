package com.realestate.transaction.service;

import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.dto.SearchResponse;
import com.realestate.transaction.repository.BuildingRepository;
import com.realestate.transaction.service.RegionAggregates.RegionAggregate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 건물과 지역을 이름으로 찾는다.
 * <ul>
 *   <li>띄어쓰기와 대소문자를 무시하고, 이름 어디에든 검색어가 들어 있으면 찾는다. 이름이 없는 건물은 나오지 않는다.</li>
 *   <li>건물은 검색어가 두 글자 이상일 때만 찾는다. 이름을 두 글자 조각으로 찾기 때문이다 (지역은 한 글자로도 찾는다).</li>
 *   <li>이름이 검색어로 시작하는 것을 먼저 보여 준다 (지역은 "성남시 분당구"의 "분당"처럼 띄어 쓴 뒤 낱말이 검색어로 시작해도 같다).
 *       그 안에서는 지도 중심(center)에서 가까운 것을 먼저, 중심을 모르면 큰 것(건물은 세대수, 지역은 건물 수)을 먼저 보여 준다.
 *       지역은 가까운 순서보다 앞서 시군구를 법정동보다 먼저 둔다.</li>
 *   <li>요청한 주거 형태들의 좌표가 있는 건물만 대상이다. 지역도 그런 건물이 하나라도 있는 곳만 나온다.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SearchService {

    static final int MAX_REGIONS = 5;
    static final int MAX_BUILDINGS = 10;
    /** 건물을 찾기 시작하는 검색어 길이. 이름 색인이 두 글자 조각이라 그보다 짧으면 색인이 걸러 주지 못한다 */
    static final int MIN_BUILDING_WORD_LENGTH = 2;

    private final BuildingRepository buildingRepository;
    private final RegionAggregates regionAggregates;

    /** @param center 지도 중심. 모르면 null */
    public SearchResponse search(String query, Set<HousingType> housingTypes, Center center) {
        String word = query == null ? "" : query.replaceAll("\\s+", "");
        if (word.isEmpty()) {
            return new SearchResponse(List.of(), List.of());
        }
        return new SearchResponse(searchRegions(word, housingTypes, center), searchBuildings(word, housingTypes, center));
    }

    private List<SearchResponse.Region> searchRegions(String word, Set<HousingType> housingTypes, Center center) {
        String lowerWord = word.toLowerCase(Locale.ROOT);
        Comparator<RegionAggregate> order = Comparator
                .comparing((RegionAggregate region) -> !startsWithWord(region.name(), lowerWord))
                .thenComparing(region -> region.unit() != RegionUnit.SIGUNGU)
                .thenComparingDouble(region -> center == null ? 0 : center.squaredDistanceTo(region))
                .thenComparing(Comparator.comparingLong(RegionAggregate::buildingCount).reversed())
                .thenComparing(RegionAggregate::code);
        return Stream.of(RegionUnit.SIGUNGU, RegionUnit.DONG)
                .flatMap(unit -> regionAggregates.findAll(unit, housingTypes).stream())
                .filter(region -> region.name() != null && withoutSpaces(region.name()).contains(lowerWord))
                .sorted(order)
                .limit(MAX_REGIONS)
                .map(region -> new SearchResponse.Region(region.unit(), region.code(), region.name(), region.parentName(),
                        region.latitude(), region.longitude()))
                .toList();
    }

    private List<SearchResponse.Building> searchBuildings(String word, Set<HousingType> housingTypes, Center center) {
        if (word.codePointCount(0, word.length()) < MIN_BUILDING_WORD_LENGTH) {
            return List.of();
        }
        // like 의 특수 문자를 글자 그대로 찾게 한다
        String escaped = word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return buildingRepository
                .searchBuildings(HousingType.names(housingTypes), word, "%" + escaped + "%", escaped + "%",
                        center == null ? null : center.latitude(), center == null ? null : center.longitude(), MAX_BUILDINGS)
                .stream()
                .map(row -> new SearchResponse.Building(row.getId(), row.getName(), row.getRegionName(), row.getLegalDongName()))
                .toList();
    }

    /** 띄어쓰기를 뺀 이름이 검색어로 시작하거나, 띄어 쓴 뒤 낱말이 검색어로 시작하는가. */
    private static boolean startsWithWord(String name, String lowerWord) {
        return withoutSpaces(name).startsWith(lowerWord) || name.toLowerCase(Locale.ROOT).contains(" " + lowerWord);
    }

    private static String withoutSpaces(String name) {
        return name.replace(" ", "").toLowerCase(Locale.ROOT);
    }

    /** 지도 중심 좌표 (WGS84). 가까운 순으로 줄 세울 때만 쓴다. */
    public record Center(double latitude, double longitude) {

        /**
         * 지역까지 거리의 제곱 (도 단위). 순서만 비교하므로 제곱근과 실제 길이로 바꾸는 일은 하지 않는다.
         * 경도 1도는 위도가 높을수록 짧아지므로 그만큼 줄인다. BuildingRepository.searchBuildings 의 정렬 식과 같다.
         */
        double squaredDistanceTo(RegionAggregate region) {
            double latitudeGap = region.latitude().doubleValue() - latitude;
            double longitudeGap = (region.longitude().doubleValue() - longitude) * Math.cos(Math.toRadians(latitude));
            return latitudeGap * latitudeGap + longitudeGap * longitudeGap;
        }
    }
}

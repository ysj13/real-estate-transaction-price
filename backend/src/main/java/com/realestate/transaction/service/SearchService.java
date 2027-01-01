package com.realestate.transaction.service;

import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.dto.SearchResponse;
import com.realestate.transaction.dto.SearchResponse.Match;
import com.realestate.transaction.repository.BuildingRepository;
import com.realestate.transaction.repository.BuildingRepository.BuildingSearchRow;
import com.realestate.transaction.service.RegionAggregates.RegionAggregate;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 건물과 지역을 이름으로 찾는다.
 * <ul>
 *   <li>띄어쓰기와 대소문자를 무시하고, 이름 어디에든 검색어가 들어 있으면 찾는다. 이름이 없는 건물은 나오지 않는다.</li>
 *   <li>건물을 이름으로 찾는 것은 검색어가 두 글자 이상일 때만이다. 이름을 두 글자 조각으로 찾기 때문이다
 *       (지역은 한 글자로도 찾고, 찾은 지역 안의 건물은 그때도 잇는다).</li>
 *   <li>이름이 검색어로 시작하는 것을 먼저 보여 준다 (지역은 "성남시 분당구"의 "분당"처럼 띄어 쓴 뒤 낱말이 검색어로 시작해도 같다).
 *       그 안에서는 지도 중심(center)에서 가까운 것을 먼저, 중심을 모르면 큰 것(건물은 세대수, 지역은 건물 수)을 먼저 보여 준다.
 *       지역은 가까운 순서보다 앞서 시군구를 법정동보다 먼저 둔다.</li>
 *   <li>건물 목록에는 이름이 맞는 건물 뒤에, 찾은 지역 안의 건물(세대수가 많은 순)과 이름이 맞는 첫 건물 가까이의 건물(가까운 순)을 잇는다.
 *       앞에서 든 건물은 다시 넣지 않는다 (SearchResponse.Match). 이 목록을 5개씩 끊어 돌려준다.</li>
 *   <li>요청한 주거 형태들의 좌표가 있는 건물만 대상이다. 지역도 그런 건물이 하나라도 있는 곳만 나온다.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, timeoutString = "${query.timeout-seconds}")
public class SearchService {

    static final int MAX_REGIONS = 5;
    /** 건물은 한 번에 이만큼씩 돌려준다 */
    public static final int BUILDINGS_PER_PAGE = 5;
    /** 건너뛸 수 있는 건물 수의 상한. 한 검색어에서 30개까지 받는다. 건너뛴 만큼도 읽어야 해서 끝없이 받지 않는다 */
    public static final int MAX_BUILDING_OFFSET = 25;
    /** 건물을 찾기 시작하는 검색어 길이. 이름 색인이 두 글자 조각이라 그보다 짧으면 색인이 걸러 주지 못한다 */
    static final int MIN_BUILDING_WORD_LENGTH = 2;
    /** 가까이로 보는 범위: 첫 건물에서 위아래·좌우로 이만큼(도, 위도로 약 2km)의 사각형 안에서 찾는다. 색인으로 추리려고 범위를 둔다 */
    static final BigDecimal NEARBY_SPAN = new BigDecimal("0.02");

    private final BuildingRepository buildingRepository;
    private final RegionAggregates regionAggregates;

    /**
     * @param center         지도 중심. 모르면 null
     * @param buildingOffset 건물 목록에서 건너뛸 수 (0 ~ MAX_BUILDING_OFFSET). 그다음 BUILDINGS_PER_PAGE 개를 돌려준다
     */
    public SearchResponse search(String query, Set<HousingType> housingTypes, Center center, int buildingOffset) {
        String word = query == null ? "" : query.replaceAll("\\s+", "");
        if (word.isEmpty()) {
            return new SearchResponse(List.of(), List.of(), false);
        }
        List<RegionAggregate> regions = searchRegions(word, housingTypes, center);
        // 다음 쪽이 있는지 알려고 하나 더 모은다
        List<SearchResponse.Building> buildings = searchBuildings(word, HousingType.names(housingTypes), center, regions,
                buildingOffset + BUILDINGS_PER_PAGE + 1);
        int end = buildingOffset + BUILDINGS_PER_PAGE;
        return new SearchResponse(
                regions.stream()
                        .map(region -> new SearchResponse.Region(region.unit(), region.code(), region.name(), region.parentName(),
                                region.latitude(), region.longitude()))
                        .toList(),
                buildings.stream().skip(buildingOffset).limit(BUILDINGS_PER_PAGE).toList(),
                buildings.size() > end && end <= MAX_BUILDING_OFFSET);
    }

    private List<RegionAggregate> searchRegions(String word, Set<HousingType> housingTypes, Center center) {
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
                .toList();
    }

    /**
     * 건물 목록을 앞에서부터 count 개가 찰 때까지 차례로 잇는다: 이름이 맞는 건물, 찾은 지역 안의 건물, 이름이 맞는 첫 건물 가까이의 건물.
     * 앞에서 이미 든 건물은 다시 넣지 않는다. count 개보다 조금 더 올 수 있다.
     */
    private List<SearchResponse.Building> searchBuildings(String word, Set<String> housingTypes, Center center,
                                                          List<RegionAggregate> regions, int count) {
        // 어느 단계든 count 줄을 받으면 앞에서 든 건물과 겹치는 것을 빼도 모자라지 않는다
        Map<Long, SearchResponse.Building> buildings = new LinkedHashMap<>();
        List<BuildingSearchRow> named = findByName(word, housingTypes, center, count);
        add(buildings, named, Match.NAME);
        if (buildings.size() < count && !regions.isEmpty()) {
            Set<String> regionCodes = regions.stream().map(RegionAggregate::code).collect(Collectors.toSet());
            Set<String> sigunguCodes = regionCodes.stream().map(code -> code.substring(0, 5)).collect(Collectors.toSet());
            add(buildings, buildingRepository.findLargestInRegions(housingTypes, sigunguCodes, regionCodes, count), Match.REGION);
        }
        if (buildings.size() < count && !named.isEmpty()) {
            BuildingSearchRow first = named.getFirst();
            add(buildings, buildingRepository.findNearest(housingTypes,
                    first.getLatitude().doubleValue(), first.getLongitude().doubleValue(),
                    first.getLatitude().subtract(NEARBY_SPAN), first.getLongitude().subtract(NEARBY_SPAN),
                    first.getLatitude().add(NEARBY_SPAN), first.getLongitude().add(NEARBY_SPAN), count), Match.NEARBY);
        }
        return List.copyOf(buildings.values());
    }

    private List<BuildingSearchRow> findByName(String word, Set<String> housingTypes, Center center, int limit) {
        if (word.codePointCount(0, word.length()) < MIN_BUILDING_WORD_LENGTH) {
            return List.of();
        }
        // like 의 특수 문자를 글자 그대로 찾게 한다
        String escaped = word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return buildingRepository.searchBuildings(housingTypes, word, "%" + escaped + "%", escaped + "%",
                center == null ? null : center.latitude(), center == null ? null : center.longitude(), limit);
    }

    /** 아직 들지 않은 건물을 그 까닭으로 넣는다. */
    private static void add(Map<Long, SearchResponse.Building> buildings, List<BuildingSearchRow> rows, Match match) {
        rows.forEach(row -> buildings.putIfAbsent(row.getId(),
                new SearchResponse.Building(row.getId(), row.getName(), row.getRegionName(), row.getLegalDongName(), match)));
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

package com.realestate.transaction.register;

import com.realestate.transaction.register.RegisterRows.Title;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 한 필지를 여러 단지가 같이 쓸 때, 대장 표제부의 동별 세대수를 단지별로 나눈다.
 * <p>
 * 실거래 자료는 단지를 잘게 나누는데(예: 한일타운대림·쌍용·우성·태영) 대장과 K-apt 는 필지 하나로 본다.
 * 거래에는 동 번호가 적혀 있으므로, 단지마다 거래된 동을 모아 그 동들의 세대수를 더한다.
 * <p>
 * 정확히 나눠질 때만 값을 낸다: 대장의 동(세대수가 있는 동)과 거래된 동이 똑같고, 동마다 거래된 단지가 하나뿐이어야 한다.
 * 거래가 없는 동이 있으면 그 동이 어느 단지 것인지 알 수 없고, 대장에 없는 동이 거래됐으면 대장이 그 단지를 다 담고 있지 않다.
 * 어느 쪽이든 그 필지는 통째로 건너뛴다.
 */
final class DongSplit {

    private DongSplit() {
    }

    /**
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
        Set<String> missing = new HashSet<>();
        dongsByBuilding.forEach((id, dongs) -> {
            for (String dong : dongs) {
                if (!householdsByDong.containsKey(dong)) {
                    missing.add(dong);
                } else if (owner.put(dong, id) != null) {
                    contested.add(dong);
                }
            }
        });
        // 거래된 동이 대장에 없으면, 그 단지의 동 일부가 다른 필지에 적혀 있어 세대수가 모자라게 나온다
        if (!missing.isEmpty() || !contested.isEmpty() || !owner.keySet().equals(householdsByDong.keySet())) {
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

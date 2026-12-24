package com.realestate.transaction.building;

import com.realestate.transaction.domain.HousingType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 같은 공동주택코드를 가진 필지를 한 묶음으로 합친다. 묶음 하나가 건물 하나가 된다.
 * <ul>
 *   <li>대장에 그 주거 형태의 호가 있는 필지(대상 필지)만 묶는다. 그 밖의 필지는 버린다.</li>
 *   <li>주거 형태가 같은 필지끼리만 묶는다. 한 필지의 아파트와 오피스텔은 따로다.</li>
 *   <li>필지 하나가 공동주택코드 여럿에 걸려 있으면 그 코드들의 필지가 모두 한 묶음이 된다.</li>
 *   <li>묶음의 대표는 그 묶음에서 가장 작은 필지 번호다.</li>
 * </ul>
 * 호를 하나씩 받으면서 묶음만 쌓는다. 호 수백만 줄을 들고 있지 않는다.
 */
final class ComplexParcelGroups {

    /** 주거 형태가 붙은 필지 */
    record Parcel(String pnu, HousingType housingType) {
    }

    /** 다른 필지와 묶인 필지 한 줄. 묶음의 대표 필지 자신은 들어가지 않는다 */
    record Member(String pnu, HousingType housingType, String rootPnu) {
    }

    private record Complex(String complexCode, HousingType housingType) {
    }

    private final Set<Parcel> targets;
    /** 공동주택코드마다 처음 본 필지. 같은 코드의 다음 필지를 여기에 합친다 */
    private final Map<Complex, Parcel> firstParcels = new HashMap<>();
    /** 묶음 안에서 위로 올라가는 길. 대표 필지는 여기에 없다 */
    private final Map<Parcel, Parcel> parents = new HashMap<>();

    /** @param targets 대장에 그 주거 형태의 호가 있는 필지 */
    ComplexParcelGroups(Set<Parcel> targets) {
        this.targets = targets;
    }

    /**
     * 호 하나를 받는다.
     *
     * @return 대상 필지의 호라서 묶는 데 썼으면 true
     */
    boolean add(String complexCode, HousingType housingType, String pnu) {
        Parcel parcel = new Parcel(pnu, housingType);
        if (!targets.contains(parcel)) {
            return false;
        }
        Parcel first = firstParcels.putIfAbsent(new Complex(complexCode, housingType), parcel);
        if (first != null && !first.equals(parcel)) {
            union(first, parcel);
        }
        return true;
    }

    /** @return 다른 필지와 묶인 필지들. 주거 형태, 필지 번호 순서 */
    List<Member> members() {
        List<Member> members = new ArrayList<>();
        for (Parcel parcel : List.copyOf(parents.keySet())) {
            members.add(new Member(parcel.pnu(), parcel.housingType(), root(parcel).pnu()));
        }
        members.sort(Comparator.comparing(Member::housingType).thenComparing(Member::pnu));
        return members;
    }

    /** 두 묶음을 합친다. 필지 번호가 작은 쪽 대표가 합친 묶음의 대표가 된다. */
    private void union(Parcel a, Parcel b) {
        Parcel rootA = root(a);
        Parcel rootB = root(b);
        int order = rootA.pnu().compareTo(rootB.pnu());
        if (order < 0) {
            parents.put(rootB, rootA);
        } else if (order > 0) {
            parents.put(rootA, rootB);
        }
    }

    /** 묶음의 대표를 찾고, 지나온 필지를 대표 바로 아래로 옮겨 다음에는 빨리 찾게 한다. */
    private Parcel root(Parcel parcel) {
        Parcel root = parcel;
        for (Parcel parent = parents.get(root); parent != null; parent = parents.get(root)) {
            root = parent;
        }
        Parcel current = parcel;
        while (!current.equals(root)) {
            current = parents.put(current, root);
        }
        return root;
    }
}

package com.realestate.transaction.building;

import static com.realestate.transaction.domain.HousingType.APT;
import static com.realestate.transaction.domain.HousingType.OFFI;
import static com.realestate.transaction.domain.HousingType.ROW;
import static org.assertj.core.api.Assertions.assertThat;

import com.realestate.transaction.building.ComplexParcelGroups.Member;
import com.realestate.transaction.building.ComplexParcelGroups.Parcel;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ComplexParcelGroupsTest {

    private static final String P1 = "0000000000100010000";
    private static final String P2 = "0000000000100020000";
    private static final String P3 = "0000000000100030000";
    private static final String P4 = "0000000000100040000";

    @Test
    void 같은_공동주택코드의_필지는_가장_작은_필지_번호로_묶인다() {
        ComplexParcelGroups groups = new ComplexParcelGroups(
                Set.of(new Parcel(P1, APT), new Parcel(P2, APT), new Parcel(P3, APT)));

        // 호가 여럿이라 같은 필지가 여러 번 들어온다
        groups.add("C1", APT, P3);
        groups.add("C1", APT, P3);
        groups.add("C1", APT, P1);
        groups.add("C1", APT, P2);
        groups.add("C1", APT, P1);

        assertThat(groups.members()).containsExactly(new Member(P2, APT, P1), new Member(P3, APT, P1));
    }

    @Test
    void 필지_하나가_공동주택코드_여럿에_걸리면_이어서_한_묶음이_된다() {
        ComplexParcelGroups groups = new ComplexParcelGroups(
                Set.of(new Parcel(P1, APT), new Parcel(P2, APT), new Parcel(P3, APT), new Parcel(P4, APT)));

        groups.add("C1", APT, P4);
        groups.add("C1", APT, P3);
        groups.add("C2", APT, P2);
        groups.add("C2", APT, P1);
        // P3 이 두 코드에 걸려 두 묶음을 잇는다
        groups.add("C2", APT, P3);

        assertThat(groups.members()).containsExactly(
                new Member(P2, APT, P1), new Member(P3, APT, P1), new Member(P4, APT, P1));
    }

    @Test
    void 주거_형태가_다르면_같은_공동주택코드라도_묶지_않는다() {
        ComplexParcelGroups groups = new ComplexParcelGroups(
                Set.of(new Parcel(P1, APT), new Parcel(P2, ROW), new Parcel(P3, APT), new Parcel(P3, ROW)));

        groups.add("C1", APT, P1);
        groups.add("C1", ROW, P2);
        groups.add("C1", APT, P3);
        groups.add("C1", ROW, P3);

        assertThat(groups.members()).containsExactly(new Member(P3, APT, P1), new Member(P3, ROW, P2));
    }

    @Test
    void 대장에_그_주거_형태의_호가_없는_필지는_묶지_않는다() {
        ComplexParcelGroups groups = new ComplexParcelGroups(Set.of(new Parcel(P1, APT), new Parcel(P2, OFFI)));

        assertThat(groups.add("C1", APT, P1)).isTrue();
        // P2 는 대장에 오피스텔 호만 있고, P3 은 대장에 없다
        assertThat(groups.add("C1", APT, P2)).isFalse();
        assertThat(groups.add("C1", APT, P3)).isFalse();

        assertThat(groups.members()).isEmpty();
    }

    @Test
    void 필지가_하나뿐인_공동주택코드는_결과에_없다() {
        ComplexParcelGroups groups = new ComplexParcelGroups(Set.of(new Parcel(P1, APT), new Parcel(P2, APT)));

        groups.add("C1", APT, P1);
        groups.add("C2", APT, P2);

        assertThat(groups.members()).isEmpty();
    }
}

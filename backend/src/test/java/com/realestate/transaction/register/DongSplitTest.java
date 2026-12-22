package com.realestate.transaction.register;

import static org.assertj.core.api.Assertions.assertThat;

import com.realestate.transaction.register.RegisterRows.Title;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DongSplitTest {

    private static final List<Title> TITLES = List.of(
            title("101동", 100), title("102동", 120), title("제103동", 80), title("104", 60), title("상가동", 0));

    @Test
    void 거래된_동의_세대수를_단지별로_더한다() {
        Map<Long, Integer> result = DongSplit.split(TITLES,
                Map.of(1L, Set.of("101", "102"), 2L, Set.of("103", "104")));

        assertThat(result).containsOnly(Map.entry(1L, 220), Map.entry(2L, 140));
    }

    @Test
    void 정확히_나눠지지_않으면_아무것도_돌려주지_않는다() {
        // 104동은 거래가 없어 어느 단지 것인지 모른다
        assertThat(DongSplit.split(TITLES, Map.of(1L, Set.of("101", "102"), 2L, Set.of("103")))).isEmpty();
        // 대장에 없는 999동이 거래됐다. 그 단지의 동 일부가 다른 필지에 있을 수 있다
        assertThat(DongSplit.split(TITLES, Map.of(1L, Set.of("101", "102"), 2L, Set.of("103", "104", "999")))).isEmpty();
        // 102동이 두 단지에서 거래됐다
        assertThat(DongSplit.split(TITLES, Map.of(1L, Set.of("101", "102"), 2L, Set.of("102", "103", "104"))))
                .isEmpty();
        // 대장에 맞는 동이 없는 단지가 있다
        assertThat(DongSplit.split(TITLES, Map.of(1L, Set.of("101", "102", "103", "104"), 2L, Set.of("가"))))
                .isEmpty();
        assertThat(DongSplit.split(List.of(title("", 0)), Map.of(1L, Set.of("101")))).isEmpty();
    }

    @Test
    void 동_이름을_같은_꼴로_맞춘다() {
        assertThat(DongSplit.normalize("제101동")).isEqualTo("101");
        assertThat(DongSplit.normalize(" 0101 동")).isEqualTo("101");
        assertThat(DongSplit.normalize("가동")).isEqualTo("가");
        assertThat(DongSplit.normalize("동")).isEqualTo("동");
        assertThat(DongSplit.normalize("0")).isEqualTo("0");
    }

    private static Title title(String dong, int households) {
        return new Title("1111010100100010000", dong, households, 0, null, null, null);
    }
}

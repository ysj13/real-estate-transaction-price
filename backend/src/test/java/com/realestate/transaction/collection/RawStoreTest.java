package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** 개발 DB 에 실제로 넣어 보고, 테스트가 끝나면 되돌린다 (@Transactional). */
@SpringBootTest
@Transactional
class RawStoreTest {

    private static final String SOURCE = "TEST_RAW_STORE";

    @Autowired
    private RawStore rawStore;

    @Test
    void 넣은_원본을_순서대로_읽는다() {
        int count = rawStore.replace(SOURCE, "A", List.of("{\"aptNm\":\"가\"}", "{\"aptNm\":\"나\"}"));

        assertThat(count).isEqualTo(2);
        assertThat(rawStore.findPayloads(SOURCE, "A"))
                .hasSize(2)
                .first().asString().contains("가");
    }

    @Test
    void 같은_조건으로_다시_넣으면_새_것으로_바뀐다() {
        rawStore.replace(SOURCE, "A", List.of("{\"n\":\"1\"}", "{\"n\":\"2\"}", "{\"n\":\"3\"}"));
        rawStore.replace(SOURCE, "A", List.of("{\"n\":\"9\"}"));

        assertThat(rawStore.findPayloads(SOURCE, "A")).singleElement().asString().contains("9");
    }

    @Test
    void 다른_조건의_원본은_건드리지_않는다() {
        rawStore.replace(SOURCE, "A", List.of("{\"n\":\"1\"}"));
        rawStore.replace(SOURCE, "B", List.of("{\"n\":\"2\"}"));
        rawStore.replace(SOURCE, "A", List.of());

        assertThat(rawStore.findPayloads(SOURCE, "A")).isEmpty();
        assertThat(rawStore.findPayloads(SOURCE, "B")).hasSize(1);
    }

    @Test
    void 원본이_있는_조회_조건을_겹치지_않게_글자순으로_읽는다() {
        rawStore.replace(SOURCE, "00000-202610", List.of("{\"n\":\"1\"}", "{\"n\":\"2\"}"));
        rawStore.replace(SOURCE, "00000-202609", List.of("{\"n\":\"3\"}"));
        rawStore.replace(SOURCE, "00000-202611", List.of());
        rawStore.replace(SOURCE + "_OTHER", "00000-202601", List.of("{\"n\":\"4\"}"));

        assertThat(rawStore.findRequestKeys(SOURCE)).containsExactly("00000-202609", "00000-202610");
    }
}

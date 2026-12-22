package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 원본을 서비스 테이블에 반영하는지 개발 DB 에서 확인한다. 테스트가 끝나면 되돌린다.
 * 실제 데이터와 섞이지 않게 없는 시군구 코드(00000)와 없는 단지 코드(00000-*)를 쓴다.
 */
@SpringBootTest
@Transactional
class TradeApplyServiceTest {

    private static final String SIGUNGU_CODE = "00000";
    private static final String DEAL_YEAR_MONTH = "202610";
    private static final String REQUEST_KEY = "00000-202610";

    @Autowired
    private TradeApplyService tradeApplyService;

    @Autowired
    private RawStore rawStore;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void 처음_보는_단지_코드면_건물과_단지_코드와_주소를_만들고_거래를_넣는다() {
        saveRaw(testItems());

        int count = tradeApplyService.apply(SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(count).isEqualTo(2);
        assertThat(countOf("trade_source where source_seq like '00000-%'")).isEqualTo(2);
        assertThat(countOf("sale_transaction where sigungu_code = '00000'")).isEqualTo(2);
        Map<String, Object> row = jdbcTemplate.queryForMap("""
                select b.name, b.legal_dong_name, b.road_address, a.road_key, a.pnu, s.deal_amount, s.deal_date::text as deal_date
                from trade_source t
                join building b on b.id = t.building_id
                join building_address a on a.building_id = b.id
                join sale_transaction s on s.trade_source_id = t.id
                where t.source_seq = '00000-456'
                """);
        assertThat(row).containsEntry("name", "압구정화이트빌")
                .containsEntry("legal_dong_name", "신사동")
                .containsEntry("road_address", "논현로154길 11")
                .containsEntry("road_key", "116804166147-0-11-0")
                .containsEntry("deal_amount", 60_000)
                .containsEntry("deal_date", "2026-10-02");
    }

    @Test
    void 다시_반영해도_건물은_늘지_않고_거래는_그_달_것으로_바뀐다() {
        List<AptTradeItem> items = testItems();
        saveRaw(items);
        tradeApplyService.apply(SIGUNGU_CODE, DEAL_YEAR_MONTH);
        long buildingsBefore = countOf("building");

        // 다시 받았더니 한 건이 줄어든 상황
        saveRaw(items.subList(0, 1));
        int count = tradeApplyService.apply(SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(count).isEqualTo(1);
        assertThat(countOf("building")).isEqualTo(buildingsBefore);
        assertThat(countOf("sale_transaction where sigungu_code = '00000'")).isEqualTo(1);
    }

    @Test
    void 원본이_없으면_그_달의_거래를_모두_지운다() {
        saveRaw(testItems());
        tradeApplyService.apply(SIGUNGU_CODE, DEAL_YEAR_MONTH);

        saveRaw(List.of());
        int count = tradeApplyService.apply(SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(count).isZero();
        assertThat(countOf("sale_transaction where sigungu_code = '00000'")).isZero();
    }

    @Test
    @SuppressWarnings("unchecked")
    void 옆_시군구_코드로_먼저_만들어진_건물은_거래가_더_많은_시군구로_옮긴다() {
        // 옆 시군구(00001) 응답에 한 건이 섞여 와서 건물이 그쪽으로 만들어진 상황
        List<AptTradeItem> strayed = testItems().subList(0, 1).stream()
                .map(item -> {
                    Map<String, Object> fields = jsonMapper.convertValue(item, Map.class);
                    fields.put("sggCd", "00001");
                    return jsonMapper.convertValue(fields, AptTradeItem.class);
                })
                .toList();
        rawStore.replace(TradeCollectService.SOURCE, "00001-202609",
                strayed.stream().map(jsonMapper::writeValueAsString).toList());
        tradeApplyService.apply("00001", "202609");
        String sourceSeq = strayed.getFirst().aptSeq();
        Long buildingId = jdbcTemplate.queryForObject(
                "select building_id from trade_source where source_seq = ?", Long.class, sourceSeq);
        jdbcTemplate.update("insert into building_map (building_id, latitude, longitude, source) values (?, 37.5, 127.0, 'VWORLD_PARCEL')",
                buildingId);
        assertThat(sigunguOf(buildingId)).isEqualTo("00001");

        // 제 시군구에서 같은 단지 거래가 두 건 온다
        AptTradeItem own = testItems().getFirst();
        saveRaw(List.of(own, own));
        tradeApplyService.apply(SIGUNGU_CODE, DEAL_YEAR_MONTH);

        assertThat(sigunguOf(buildingId)).isEqualTo(own.sggCd());
        assertThat(jdbcTemplate.queryForObject("select pnu from building_address where building_id = ?", String.class, buildingId))
                .startsWith(own.sggCd());
        assertThat(countOf("building_map where building_id = " + buildingId)).isZero();
    }

    private String sigunguOf(Long buildingId) {
        return jdbcTemplate.queryForObject("select sigungu_code from building where id = ?", String.class, buildingId);
    }

    private void saveRaw(List<AptTradeItem> items) {
        rawStore.replace(TradeCollectService.SOURCE, REQUEST_KEY,
                items.stream().map(jsonMapper::writeValueAsString).toList());
    }

    /** 실제 응답 두 건의 단지 코드만 테스트용(00000-*)으로 바꾼다. */
    @SuppressWarnings("unchecked")
    private List<AptTradeItem> testItems() {
        try (InputStream in = getClass().getResourceAsStream("/molit/apt-trade-two-items.xml")) {
            return new AptTradeResponseParser().parsePage(in.readAllBytes()).items().stream()
                    .map(item -> {
                        Map<String, Object> fields = jsonMapper.convertValue(item, Map.class);
                        fields.put("aptSeq", item.aptSeq().replace("11680-", "00000-"));
                        return jsonMapper.convertValue(fields, AptTradeItem.class);
                    })
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private long countOf(String tableAndCondition) {
        return jdbcTemplate.queryForObject("select count(*) from " + tableAndCondition, Long.class);
    }
}

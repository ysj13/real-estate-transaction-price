package com.realestate.transaction.collection;

import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 원본(raw.api_response)을 읽어 거래 테이블에 반영한다. 수집의 세 번째 단계다.
 * 매매는 sale_transaction, 전세·월세는 rent_transaction 에 넣는다 ({@link TradeKind}).
 * <ul>
 *   <li>거래는 필지 번호로 계약일에 서 있던 건물을 찾아 붙이고, 그 건물의 평형에도 붙인다.
 *       찾는 규칙은 거래 종류와 상관없이 하나다 ({@link BuildingLink}). 찾지 못하면 건물 없이 넣는다.</li>
 *   <li>건물의 주거 형태는 건축물대장이 정하고 거래의 주거 형태는 받은 API 가 정해서, 붙은 건물과 거래의 주거 형태가
 *       다를 수 있다 (대장은 아파트인데 연립·다세대 API 로 거래가 오는 5층 건물 등).</li>
 *   <li>건물과 평형은 만들지도 고치지도 않는다. 둘 다 건축물대장으로만 만든다.
 *       건물의 실거래 단지명만 이 묶음이 건드린 건물에 한해 다시 정한다 ({@link BuildingTradeName}).</li>
 *   <li>거래는 고유 번호가 없어서 시군구 + 계약월 단위로 지우고 다시 넣는다.
 *       같은 묶음을 두 곳에서 한꺼번에 반영해도 거래가 두 벌 들어가지 않게 묶음 단위 잠금을 잡고 한다.</li>
 * </ul>
 */
@Service
public class TradeApplyService {

    private static final DateTimeFormatter YEAR_MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    private final RawStore rawStore;
    private final JdbcTemplate jdbcTemplate;
    private final Map<TradeKind, TradeWriter> writers;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public TradeApplyService(RawStore rawStore, JdbcTemplate jdbcTemplate, List<TradeWriter> writers) {
        this.rawStore = rawStore;
        this.jdbcTemplate = jdbcTemplate;
        this.writers = writers.stream().collect(Collectors.toMap(TradeWriter::kind, Function.identity()));
    }

    /**
     * 한 시군구의 한 계약월을 반영한 결과.
     *
     * @param tradeCount  넣은 거래 건수
     * @param linkedCount 그 가운데 건물(서 있는 건물이나 헐린 건물)에 붙은 거래 건수
     */
    public record ApplyResult(int tradeCount, int linkedCount) {
    }

    /**
     * 한 API 에서 받은 한 시군구의 한 계약월 원본을 그 API 의 거래 테이블에 반영한다. 거래의 주거 형태는 그 API 의 것이다.
     * 여러 번 실행해도 결과가 같다. 원본이 0건이면 그 달의 거래를 모두 지운다 (실제로 거래가 없는 달).
     *
     * @param source        원본을 받은 API
     * @param sigunguCode   수집할 때 요청한 시군구 코드. 거래의 sigungu_code 에 넣는다
     * @param dealYearMonth 계약년월 (YYYYMM)
     * @throws IllegalStateException 원본에 그 계약월이 아닌 거래가 있을 때 (그 달을 지우고 다시 넣는 기준이 깨진다)
     */
    @Transactional
    public ApplyResult apply(TradeSource source, String sigunguCode, String dealYearMonth) {
        YearMonth month = YearMonth.parse(dealYearMonth, YEAR_MONTH);
        Date monthStart = Date.valueOf(month.atDay(1));
        Date nextMonthStart = Date.valueOf(month.plusMonths(1).atDay(1));

        String requestKey = TradeCollectService.requestKeyOf(sigunguCode, dealYearMonth);
        String housingType = source.housingType().name();
        lockBatch(requestKey + "-" + source.name());
        List<TradeItem> items = new ArrayList<>();
        for (String payload : rawStore.findPayloads(source.name(), requestKey)) {
            TradeItem item = jsonMapper.readValue(payload, TradeItem.class);
            LocalDate dealDate = TradeItemConverter.dealDateOf(item);
            if (!YearMonth.from(dealDate).equals(month)) {
                throw new IllegalStateException("원본에 요청한 계약월이 아닌 거래가 있습니다: " + sigunguCode + " "
                        + dealYearMonth + ", 계약일=" + dealDate + ", 단지명=" + TradeItemConverter.complexNameOf(item));
            }
            items.add(item);
        }

        // 테이블 이름은 TradeKind 의 상수라 문장에 그대로 붙여도 된다.
        String monthOfBatch = source.kind().table()
                + " where sigungu_code = ? and housing_type = ? and deal_date >= ? and deal_date < ?";
        // 지우기 전과 넣은 뒤에 이 묶음의 거래가 붙어 있는 건물이 이 묶음이 건드린 건물이다
        String buildingsOfBatch = "select distinct building_id from " + monthOfBatch + " and building_id is not null";
        Set<Long> touchedBuildingIds = new TreeSet<>(
                jdbcTemplate.queryForList(buildingsOfBatch, Long.class, sigunguCode, housingType, monthStart, nextMonthStart));
        jdbcTemplate.update("delete from " + monthOfBatch, sigunguCode, housingType, monthStart, nextMonthStart);
        writers.get(source.kind()).insert(housingType, sigunguCode, items, new LegalDongCodes(jdbcTemplate)::codeOf);
        touchedBuildingIds.addAll(
                jdbcTemplate.queryForList(buildingsOfBatch, Long.class, sigunguCode, housingType, monthStart, nextMonthStart));
        BuildingTradeName.refresh(jdbcTemplate, touchedBuildingIds);

        int linkedCount = jdbcTemplate.queryForObject("select count(*) from " + monthOfBatch
                        + " and (building_id is not null or closed_building_id is not null)",
                Integer.class, sigunguCode, housingType, monthStart, nextMonthStart);
        return new ApplyResult(items.size(), linkedCount);
    }

    /**
     * 같은 묶음(API + 시군구 + 계약월)을 반영하는 다른 트랜잭션이 끝날 때까지 기다린다.
     * 잠금은 이 트랜잭션이 끝나면 저절로 풀린다. 원본을 읽기 전에 잡으므로, 뒤에 온 쪽은 앞 트랜잭션이 커밋한 뒤의
     * 원본과 거래를 보고 지우고 다시 넣는다 (문장마다 그때까지 커밋된 것을 보는 기본 격리 수준 read committed 기준).
     */
    private void lockBatch(String lockKey) {
        jdbcTemplate.query("select pg_advisory_xact_lock(hashtext(?))", rs -> { }, lockKey);
    }
}

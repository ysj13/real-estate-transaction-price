package com.realestate.transaction.collection;

import com.realestate.transaction.collection.TradeItemConverter.BuildingSeed;
import com.realestate.transaction.collection.TradeItemConverter.SaleRow;
import java.sql.Date;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 원본(raw.api_response)을 읽어 서비스 테이블에 반영한다. 수집의 세 번째 단계다.
 * <ul>
 *   <li>처음 보는 단지 코드(aptSeq)면 건물, 단지 코드, 주소를 한 벌 만든다. 초기 적재에서는 단지 코드 1개가 건물 1개다.</li>
 *   <li>이미 있는 단지 코드면 건물은 건드리지 않는다 (건축물대장 등으로 채운 값을 덮어쓰지 않으려고).</li>
 *   <li>거래는 고유 번호가 없어서 시군구 + 계약월 단위로 지우고 다시 넣는다.</li>
 * </ul>
 * 거래가 많아 JPA 대신 JdbcTemplate 묶음 저장을 쓴다.
 */
@Service
@RequiredArgsConstructor
public class TradeApplyService {

    private static final String HOUSING_TYPE = TradeItemConverter.HOUSING_TYPE;
    private static final int BATCH_SIZE = 500;

    private final RawStore rawStore;
    private final JdbcTemplate jdbcTemplate;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    /** 단지 코드가 가리키는 건물과 단지 코드 행. */
    private record SourceRef(long tradeSourceId, long buildingId) {
    }

    /**
     * 한 시군구의 한 계약월 원본을 서비스 테이블에 반영한다. 여러 번 실행해도 결과가 같다.
     * 원본이 0건이면 그 달의 거래를 모두 지운다 (실제로 거래가 없는 달).
     *
     * @return 넣은 거래 건수
     */
    @Transactional
    public int apply(String sigunguCode, String dealYearMonth) {
        List<AptTradeItem> items = rawStore
                .findPayloads(TradeCollectService.SOURCE, TradeCollectService.requestKeyOf(sigunguCode, dealYearMonth))
                .stream()
                .map(payload -> jsonMapper.readValue(payload, AptTradeItem.class))
                .toList();

        // 단지 코드별 첫 항목으로 건물 재료를 만든다 (넣은 순서 유지).
        Map<String, BuildingSeed> seeds = new LinkedHashMap<>();
        List<SaleRow> sales = new ArrayList<>(items.size());
        for (AptTradeItem item : items) {
            SaleRow sale = TradeItemConverter.toSaleRow(item);
            sales.add(sale);
            seeds.computeIfAbsent(sale.sourceSeq(), seq -> TradeItemConverter.toBuildingSeed(item, sigunguCode));
        }

        Map<String, SourceRef> sources = findSources(new ArrayList<>(seeds.keySet()));
        for (BuildingSeed seed : seeds.values()) {
            if (!sources.containsKey(seed.sourceSeq())) {
                sources.put(seed.sourceSeq(), createBuilding(seed));
            }
        }

        jdbcTemplate.update(
                "delete from sale_transaction where sigungu_code = ? and deal_year_month = ? and housing_type = ?",
                sigunguCode, dealYearMonth, HOUSING_TYPE);
        insertSales(sigunguCode, dealYearMonth, sales, sources);
        return sales.size();
    }

    private Map<String, SourceRef> findSources(List<String> sourceSeqs) {
        Map<String, SourceRef> found = new HashMap<>();
        if (sourceSeqs.isEmpty()) {
            return found;
        }
        jdbcTemplate.query(
                "select source_seq, id, building_id from trade_source where housing_type = ? and source_seq = any(?)",
                ps -> {
                    ps.setString(1, HOUSING_TYPE);
                    ps.setArray(2, ps.getConnection().createArrayOf("varchar", sourceSeqs.toArray()));
                },
                rs -> {
                    found.put(rs.getString("source_seq"), new SourceRef(rs.getLong("id"), rs.getLong("building_id")));
                });
        return found;
    }

    private SourceRef createBuilding(BuildingSeed seed) {
        Long buildingId = jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, build_year, sigungu_code, legal_dong_code, legal_dong_name,
                                      jibun, road_address, is_land_leasehold)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                returning id
                """, Long.class,
                HOUSING_TYPE, seed.sourceName(), seed.buildYear(), seed.sigunguCode(), seed.legalDongCode(),
                seed.legalDongName(), seed.jibun(), seed.roadAddress(), seed.landLeasehold());
        Long tradeSourceId = jdbcTemplate.queryForObject("""
                insert into trade_source (building_id, housing_type, source_seq, source_name)
                values (?, ?, ?, ?)
                returning id
                """, Long.class,
                buildingId, HOUSING_TYPE, seed.sourceSeq(), seed.sourceName());
        // 건물을 찾는 주소. 도로명 키와 필지 번호가 둘 다 없으면 찾는 데 쓸 수 없으므로 만들지 않는다.
        if (seed.roadKey() != null || seed.pnu() != null) {
            jdbcTemplate.update("""
                    insert into building_address (building_id, road_key, road_name, pnu, is_main)
                    values (?, ?, ?, ?, true)
                    """, buildingId, seed.roadKey(), seed.roadName(), seed.pnu());
        }
        return new SourceRef(tradeSourceId, buildingId);
    }

    private void insertSales(String sigunguCode, String dealYearMonth, List<SaleRow> sales, Map<String, SourceRef> sources) {
        jdbcTemplate.batchUpdate("""
                insert into sale_transaction (building_id, trade_source_id, housing_type, sigungu_code, deal_year_month,
                                              deal_date, deal_amount, exclusive_area, floor, dong, deal_type,
                                              is_canceled, canceled_date, registered_date,
                                              seller_type, buyer_type, agent_sigungu_name)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, sales, BATCH_SIZE, (ps, sale) -> {
            SourceRef source = sources.get(sale.sourceSeq());
            ps.setLong(1, source.buildingId());
            ps.setLong(2, source.tradeSourceId());
            ps.setString(3, HOUSING_TYPE);
            ps.setString(4, sigunguCode);
            ps.setString(5, dealYearMonth);
            ps.setDate(6, Date.valueOf(sale.dealDate()));
            ps.setInt(7, sale.dealAmount());
            ps.setBigDecimal(8, sale.exclusiveArea());
            ps.setObject(9, sale.floor(), Types.INTEGER);
            ps.setString(10, sale.dong());
            ps.setString(11, sale.dealType());
            ps.setBoolean(12, sale.canceled());
            ps.setDate(13, sale.canceledDate() == null ? null : Date.valueOf(sale.canceledDate()));
            ps.setDate(14, sale.registeredDate() == null ? null : Date.valueOf(sale.registeredDate()));
            ps.setString(15, sale.sellerType());
            ps.setString(16, sale.buyerType());
            ps.setString(17, sale.agentSigunguName());
        });
    }
}

package com.realestate.transaction.collection;

import com.realestate.transaction.collection.TradeItemConverter.SaleRow;
import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 원본(raw.api_response)을 읽어 거래 테이블(sale_transaction)에 반영한다. 수집의 세 번째 단계다.
 * <ul>
 *   <li>거래는 필지 번호로 building_parcel 에서 건물을 찾아 붙인다. 그 필지에 건물이 하나면 그 건물이고,
 *       여럿이면 거래를 받은 API 의 주거 형태와 같은 건물이다. 그런 건물도 없으면 거래의 전용면적과 맞는 평형을 가진
 *       건물이 하나뿐일 때 그 건물이다. 찾지 못하면 건물 없이 넣는다 (building_id 가 NULL).</li>
 *   <li>건물의 주거 형태는 건축물대장이 정하고 거래의 주거 형태는 받은 API 가 정해서, 붙은 건물과 거래의 주거 형태가
 *       다를 수 있다 (대장은 아파트인데 연립·다세대 API 로 거래가 오는 5층 건물 등).</li>
 *   <li>건물에 붙은 거래는 그 건물의 평형(building_area_type)에도 붙인다. 전용면적이 거래와 1㎡ 미만으로 다른 평형 중
 *       가장 가까운 것이고, 그런 평형이 없으면 평형 없이 넣는다 (building_area_type_id 가 NULL).
 *       건축물대장과 실거래의 전용면적이 조금 다르게 적힌 건물이 있어서 같은 값이 아니라 가까운 값으로 찾는다.</li>
 *   <li>건물과 평형은 만들지도 고치지도 않는다. 둘 다 건축물대장으로만 만든다.</li>
 *   <li>거래는 고유 번호가 없어서 시군구 + 계약월 단위로 지우고 다시 넣는다.
 *       같은 묶음을 두 곳에서 한꺼번에 반영해도 거래가 두 벌 들어가지 않게 묶음 단위 잠금을 잡고 한다.</li>
 * </ul>
 * 거래가 많아 JPA 대신 JdbcTemplate 묶음 저장을 쓴다.
 */
@Service
@RequiredArgsConstructor
public class TradeApplyService {

    private static final DateTimeFormatter YEAR_MONTH = DateTimeFormatter.ofPattern("yyyyMM");
    private static final int BATCH_SIZE = 500;

    private final RawStore rawStore;
    private final JdbcTemplate jdbcTemplate;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    /**
     * 한 시군구의 한 계약월을 반영한 결과.
     *
     * @param saleCount   넣은 거래 건수
     * @param linkedCount 그 가운데 건물에 붙은 거래 건수
     */
    public record ApplyResult(int saleCount, int linkedCount) {
    }

    /**
     * 한 API 에서 받은 한 시군구의 한 계약월 원본을 거래 테이블에 반영한다. 거래의 주거 형태는 그 API 의 것이다. 여러 번 실행해도 결과가 같다.
     * 원본이 0건이면 그 달의 거래를 모두 지운다 (실제로 거래가 없는 달).
     *
     * @param source        원본을 받은 API
     * @param sigunguCode   수집할 때 요청한 시군구 코드. sale_transaction.sigungu_code 에 넣는다
     * @param dealYearMonth 계약년월 (YYYYMM)
     * @throws IllegalStateException 원본에 그 계약월이 아닌 거래가 있을 때 (그 달을 지우고 다시 넣는 기준이 깨진다)
     */
    @Transactional
    public ApplyResult apply(TradeSource source, String sigunguCode, String dealYearMonth) {
        YearMonth month = YearMonth.parse(dealYearMonth, YEAR_MONTH);
        LocalDate monthStart = month.atDay(1);
        LocalDate nextMonthStart = month.plusMonths(1).atDay(1);

        String requestKey = TradeCollectService.requestKeyOf(sigunguCode, dealYearMonth);
        String housingType = source.housingType().name();
        lockBatch(requestKey + "-" + housingType);
        List<String> payloads = rawStore.findPayloads(source.name(), requestKey);
        LegalDongCodes legalDongCodes = new LegalDongCodes(jdbcTemplate);
        List<SaleRow> sales = new ArrayList<>(payloads.size());
        for (String payload : payloads) {
            SaleRow sale = TradeItemConverter.toSaleRow(
                    jsonMapper.readValue(payload, TradeItem.class), sigunguCode, legalDongCodes::codeOf);
            if (sale.dealDate().isBefore(monthStart) || !sale.dealDate().isBefore(nextMonthStart)) {
                throw new IllegalStateException("원본에 요청한 계약월이 아닌 거래가 있습니다: " + sigunguCode + " "
                        + dealYearMonth + ", 계약일=" + sale.dealDate() + ", 단지명=" + sale.complexName());
            }
            sales.add(sale);
        }

        jdbcTemplate.update("""
                delete from sale_transaction
                where sigungu_code = ? and housing_type = ? and deal_date >= ? and deal_date < ?
                """, sigunguCode, housingType, Date.valueOf(monthStart), Date.valueOf(nextMonthStart));
        insertSales(housingType, sigunguCode, sales);

        int linkedCount = jdbcTemplate.queryForObject("""
                select count(*) from sale_transaction
                where sigungu_code = ? and housing_type = ? and deal_date >= ? and deal_date < ?
                  and building_id is not null
                """, Integer.class, sigunguCode, housingType, Date.valueOf(monthStart), Date.valueOf(nextMonthStart));
        return new ApplyResult(sales.size(), linkedCount);
    }

    /**
     * 같은 묶음(시군구 + 계약월 + 주거 형태)을 반영하는 다른 트랜잭션이 끝날 때까지 기다린다.
     * 잠금은 이 트랜잭션이 끝나면 저절로 풀린다. 원본을 읽기 전에 잡으므로, 뒤에 온 쪽은 앞 트랜잭션이 커밋한 뒤의
     * 원본과 거래를 보고 지우고 다시 넣는다 (문장마다 그때까지 커밋된 것을 보는 기본 격리 수준 read committed 기준).
     */
    private void lockBatch(String lockKey) {
        jdbcTemplate.query("select pg_advisory_xact_lock(hashtext(?))", rs -> { }, lockKey);
    }

    /**
     * 거래를 넣는다. 건물과 평형은 넣는 문장 안에서 그 거래의 필지 번호와 전용면적으로 찾는다.
     * <ol>
     *   <li>필지에 건물이 하나면 그 건물이다.</li>
     *   <li>여럿이면 이 주거 형태의 건물이다. 한 필지에 같은 주거 형태의 건물은 하나뿐이다 (building_parcel 의 기본 키).</li>
     *   <li>그런 건물이 없으면, 전용면적이 거래와 1㎡ 미만으로 다른 평형을 가진 건물이 하나뿐일 때 그 건물이다.
     *       대장과 실거래가 같은 집을 다른 주거 형태로 나누는 건물이 있어서다 (대장은 아파트, 실거래는 연립·다세대인 도시형생활주택 등).</li>
     * </ol>
     * 평형은 그 건물의 평형 중 전용면적이 가장 가까운 것이고, 가까운 정도가 같은 평형이 둘이면 전용면적이 작은 쪽이다.
     */
    private void insertSales(String housingType, String sigunguCode, List<SaleRow> sales) {
        jdbcTemplate.batchUpdate("""
                insert into sale_transaction (building_id, building_area_type_id, housing_type, sigungu_code,
                                              legal_dong_name, jibun, complex_name, deal_date, deal_amount, exclusive_area,
                                              dong, floor, build_year, deal_type,
                                              is_canceled, canceled_date, registered_date)
                select sale.building_id,
                       (select t.id
                        from building_area_type t
                        where t.building_id = sale.building_id
                          and t.exclusive_area > sale.exclusive_area - 1 and t.exclusive_area < sale.exclusive_area + 1
                        order by abs(t.exclusive_area - sale.exclusive_area), t.exclusive_area
                        limit 1),
                       ?, ?, ?, ?, ?, ?, ?, sale.exclusive_area, ?, ?, ?, ?, ?, ?, ?
                from (values (cast(? as varchar), cast(? as numeric))) raw (pnu, exclusive_area)
                cross join lateral (
                    select raw.exclusive_area,
                           coalesce(
                               (select p.building_id
                                from building_parcel p
                                where p.pnu = raw.pnu
                                  and (p.housing_type = ?
                                       or (select count(*) from building_parcel o where o.pnu = raw.pnu) = 1)),
                               (select min(p.building_id)
                                from building_parcel p
                                where p.pnu = raw.pnu
                                  and exists (select 1
                                              from building_area_type t
                                              where t.building_id = p.building_id
                                                and t.exclusive_area > raw.exclusive_area - 1
                                                and t.exclusive_area < raw.exclusive_area + 1)
                                having count(*) = 1)) as building_id
                ) sale
                """, sales, BATCH_SIZE, (ps, sale) -> {
            ps.setString(1, housingType);
            ps.setString(2, sigunguCode);
            ps.setString(3, sale.legalDongName());
            ps.setString(4, sale.jibun());
            ps.setString(5, sale.complexName());
            ps.setDate(6, Date.valueOf(sale.dealDate()));
            ps.setInt(7, sale.dealAmount());
            ps.setString(8, sale.dong());
            ps.setObject(9, sale.floor(), Types.INTEGER);
            ps.setObject(10, sale.buildYear(), Types.INTEGER);
            ps.setString(11, sale.dealType());
            ps.setBoolean(12, sale.canceled());
            ps.setDate(13, sale.canceledDate() == null ? null : Date.valueOf(sale.canceledDate()));
            ps.setDate(14, sale.registeredDate() == null ? null : Date.valueOf(sale.registeredDate()));
            ps.setString(15, sale.pnu());
            ps.setBigDecimal(16, sale.exclusiveArea());
            ps.setString(17, housingType);
        });
    }
}

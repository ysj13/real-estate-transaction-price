package com.realestate.transaction.collection;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;

/**
 * 거래 한 건이 붙을 건물과 평형을 찾는 SQL 조각. 매매와 전월세가 같은 규칙으로 붙도록 한 곳에 둔다.
 * 넣는 문장을 {@code insert into ... select found.building_id, found.closed_building_id, AREA_TYPE_ID, ... FROM_FOUND} 모양으로 쓴다.
 * <p>
 * 후보는 그 필지에서 계약일에 서 있던 건물이고 주거 형태마다 하나다 (standing).
 * 계약일 전에 헐린 건물은 후보가 아니다. 같은 주거 형태에 서 있는 건물과 계약일 뒤에 헐린 건물이 다 있으면,
 * 서 있는 건물의 사용승인일이 계약일보다 늦지 않을 때 서 있는 건물이고(일부만 헐린 단지),
 * 아니면 헐린 건물이다(헐고 다시 짓기 전의 거래). 후보 가운데서 다음 순서로 찾는다.
 * <ol>
 *   <li>후보가 하나면 그 건물이다.</li>
 *   <li>여럿이면 거래의 주거 형태와 같은 건물이다.</li>
 *   <li>그런 건물이 없으면, 전용면적이 거래와 1㎡ 미만으로 다른 평형을 가진 건물이 하나뿐일 때 그 건물이다.
 *       대장과 실거래가 같은 집을 다른 주거 형태로 나누는 건물이 있어서다 (대장은 아파트, 실거래는 연립·다세대인 도시형생활주택 등).</li>
 * </ol>
 * 고른 건물이 서 있는 건물이면 building_id 에, 헐린 건물이면 closed_building_id 에 나온다. 찾지 못하면 둘 다 NULL 이다.
 * 평형은 서 있는 건물에 붙은 거래에만 붙인다. 그 건물의 평형 중 전용면적이 가장 가까운 것이고,
 * 가까운 정도가 같은 평형이 둘이면 전용면적이 작은 쪽이다.
 */
final class BuildingLink {

    /** 붙은 건물의 평형 번호를 내는 식. 없으면 NULL. */
    static final String AREA_TYPE_ID = """
            (select t.id
             from building_area_type t
             where t.building_id = found.building_id
               and t.exclusive_area > raw.exclusive_area - 1 and t.exclusive_area < raw.exclusive_area + 1
             order by abs(t.exclusive_area - raw.exclusive_area), t.exclusive_area
             limit 1)""";

    /** from 절. found 가 찾은 건물이다. 물음표 넷은 {@link #bind} 가 채운다. */
    static final String FROM_FOUND = """
            from (values (cast(? as varchar), cast(? as numeric), cast(? as date))) raw (pnu, exclusive_area, deal_date)
            left join lateral (
                with standing as (
                    select distinct on (housing_type) housing_type, building_id, closed_building_id
                    from (
                        select p.housing_type, p.building_id, cast(null as bigint) as closed_building_id,
                               b.approved_date, cast(null as date) as closed_date
                        from building_parcel p
                        join building b on b.id = p.building_id
                        where p.pnu = raw.pnu
                        union all
                        select c.housing_type, null, c.id, null, c.closed_date
                        from closed_building c
                        where c.pnu = raw.pnu and c.closed_date >= raw.deal_date
                    ) candidate
                    order by housing_type,
                             (closed_date is null and approved_date <= raw.deal_date) desc nulls last,
                             closed_date nulls last
                )
                (select s.building_id, s.closed_building_id, 1 as step
                 from standing s
                 where s.housing_type = ? or (select count(*) from standing) = 1)
                union all
                (select min(s.building_id), min(s.closed_building_id), 2
                 from standing s
                 where exists (select 1
                               from building_area_type t
                               where t.building_id = s.building_id
                                 and t.exclusive_area > raw.exclusive_area - 1
                                 and t.exclusive_area < raw.exclusive_area + 1)
                    or exists (select 1
                               from closed_building_area_type t
                               where t.closed_building_id = s.closed_building_id
                                 and t.exclusive_area > raw.exclusive_area - 1
                                 and t.exclusive_area < raw.exclusive_area + 1)
                 having count(*) = 1)
                order by step
                limit 1
            ) found on true
            """;

    private BuildingLink() {
    }

    /**
     * {@link #FROM_FOUND} 의 물음표 넷을 채운다.
     *
     * @param firstIndex 그 넷 가운데 첫 물음표의 번호
     * @param pnu        거래의 필지 번호. 없으면 null (건물에 붙지 않는다)
     */
    static void bind(PreparedStatement ps, int firstIndex, String pnu, BigDecimal exclusiveArea, LocalDate dealDate,
                     String housingType) throws SQLException {
        ps.setString(firstIndex, pnu);
        ps.setBigDecimal(firstIndex + 1, exclusiveArea);
        ps.setDate(firstIndex + 2, Date.valueOf(dealDate));
        ps.setString(firstIndex + 3, housingType);
    }
}

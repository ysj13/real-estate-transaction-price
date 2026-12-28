package com.realestate.transaction.collection;

import java.util.Arrays;
import java.util.Collection;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 건물의 실거래 단지명(building.trade_name)을 거래에 맞춘다.
 * 실거래 단지명은 그 건물에 붙은 모든 종류의 거래에 가장 많이 나온 단지명이다. 건수가 같으면 가나다순으로 앞선 이름이다.
 * 실거래 자료는 단지명이 없는 건물의 단지명 자리에 지번을 적어 두므로 ("(46-1517)"), 단지명이 그 거래의 지번이거나
 * 지번을 괄호로 싼 것인 거래는 단지명이 없는 거래로 보고 세지 않는다. 셀 거래가 없으면 비운다. 거래가 바뀌는 곳은 거래 반영뿐이라 {@link TradeApplyService} 가 묶음마다 부른다.
 */
final class BuildingTradeName {

    /** 거래 종류마다의 테이블에서 건물과 단지명, 지번을 모은다. 테이블 이름은 TradeKind 의 상수라 문장에 그대로 붙여도 된다. */
    private static final String ALL_TRADES = Arrays.stream(TradeKind.values())
            .map(kind -> "select building_id, complex_name, jibun from " + kind.table())
            .collect(Collectors.joining(" union all "));

    private static final String REFRESH = """
            update building b
            set trade_name = (
                select trade.complex_name
                from (%s) trade
                where trade.building_id = b.id and trade.complex_name is not null
                  and trade.complex_name is distinct from trade.jibun
                  and trade.complex_name is distinct from '(' || trade.jibun || ')'
                group by trade.complex_name
                order by count(*) desc, trade.complex_name
                limit 1)
            where b.id = any(?)
            """.formatted(ALL_TRADES);

    private BuildingTradeName() {
    }

    /**
     * 그 건물들의 실거래 단지명을 다시 정한다.
     * 같은 건물을 건드리는 다른 묶음과 엇갈리지 않게 건물 줄을 번호 순으로 먼저 잠근다.
     * 거래를 넣은 묶음은 그 건물 줄에 외래 키 잠금(key share)을 쥐고 있어서, 그것과 부딪히지 않는 잠금(no key update)으로 잡는다.
     * 잠금을 얻은 뒤의 문장은 앞선 묶음이 커밋한 거래까지 보고 센다 (기본 격리 수준 read committed).
     */
    static void refresh(JdbcTemplate jdbcTemplate, Collection<Long> buildingIds) {
        if (buildingIds.isEmpty()) {
            return;
        }
        Long[] ids = buildingIds.toArray(Long[]::new);
        jdbcTemplate.query("select id from building where id = any(?) order by id for no key update", rs -> { }, (Object) ids);
        jdbcTemplate.update(REFRESH, (Object) ids);
    }
}

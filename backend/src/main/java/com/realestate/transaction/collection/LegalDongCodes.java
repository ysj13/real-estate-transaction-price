package com.realestate.transaction.collection;

import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 법정동 이름으로 법정동 코드를 찾는다. 법정동 코드를 주지 않는 API 의 거래에서 필지 번호를 만들 때 쓴다.
 * 건물(building)에 있는 법정동에서 찾는다. 건물이 하나도 없는 법정동의 거래는 어차피 붙을 건물이 없다.
 * 한 시군구 안에서 같은 이름이 여러 코드를 가리키면 그 이름은 찾지 못한 것으로 본다.
 * 시군구마다 처음 물을 때 한 번 읽어 둔다. 묶음 하나를 반영하는 동안만 쓰고 버린다.
 */
final class LegalDongCodes {

    private final JdbcTemplate jdbcTemplate;
    /** 시군구 코드 → (법정동 이름 → 법정동 코드) */
    private final Map<String, Map<String, String>> codesBySigungu = new HashMap<>();

    LegalDongCodes(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 그 시군구에서 그 이름인 법정동의 코드 5자리. 없으면 null. */
    String codeOf(String sigunguCode, String legalDongName) {
        return codesBySigungu.computeIfAbsent(sigunguCode, this::load).get(legalDongName);
    }

    private Map<String, String> load(String sigunguCode) {
        Map<String, String> codes = new HashMap<>();
        jdbcTemplate.query("""
                select legal_dong_name, min(legal_dong_code) as legal_dong_code
                from building
                where sigungu_code = ?
                group by legal_dong_name
                having count(distinct legal_dong_code) = 1
                """,
                rs -> {
                    codes.put(rs.getString("legal_dong_name"), rs.getString("legal_dong_code"));
                }, sigunguCode);
        return codes;
    }
}

package com.realestate.transaction.register;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 표제부로 채운 단지 세대수를 전유공용면적으로 센 평형별 세대수 합과 맞춰 본다.
 * 표제부·전유공용면적 적재가 끝날 때마다 돌고, 여러 번 돌려도 결과가 같다.
 * <ul>
 *   <li>세대수가 비어 있거나 K-apt 로 채운 값인데 평형 정보가 있으면 평형별 세대수 합으로 채운다.</li>
 *   <li>세대수가 평형별 세대수 합의 3분의 1에도 못 미치면 대장에 잘못 적힌 값으로 보고 합으로 바꾼다
 *       (예: 441세대 단지에 2세대). 그보다 차이가 작으면 어느 쪽이 맞는지 알 수 없어 그대로 둔다.</li>
 *   <li>그 뒤 세대당 5대를 넘는 주차대수는 비운다 (표제부 적재와 같은 규칙).</li>
 * </ul>
 * 채우거나 바꾼 세대수는 출처(household_count_source)를 AREA_TYPE 으로 적는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HouseholdReconciler {

    /** 평형별 세대수 합이 세대수의 이 배수 이상이면 세대수를 바꾼다 */
    static final int REPLACE_RATIO = 3;
    private static final int MAX_PARKING_PER_HOUSEHOLD = 5;

    private final JdbcTemplate jdbcTemplate;

    /**
     * @param filled        비어 있던 세대수를 채운 단지 수
     * @param replaced      세대수를 바꾼 단지 수
     * @param parkingCleared 주차대수를 비운 단지 수
     */
    public record Result(int filled, int replaced, int parkingCleared) {
    }

    public Result reconcile() {
        String types = "(select building_id, sum(household_count) as households from building_area_type group by building_id) t";
        // K-apt 로 채운 세대수는 평형별 세대수 합이 생기면 그 값으로 바꾼다 (대장 → 평형 합 → K-apt 순서).
        int filled = jdbcTemplate.update("update building b set household_count = t.households,"
                + " household_count_source = 'AREA_TYPE' from " + types
                + " where t.building_id = b.id and t.households > 0"
                + " and (b.household_count is null or (b.household_count_source = 'KAPT' and b.household_count <> t.households))");
        int replaced = jdbcTemplate.update("update building b set household_count = t.households,"
                + " household_count_source = 'AREA_TYPE' from " + types
                + " where t.building_id = b.id and t.households >= b.household_count * ?", REPLACE_RATIO);
        int parkingCleared = jdbcTemplate.update(
                "update building set parking_count = null, parking_count_source = null"
                        + " where parking_count > household_count::bigint * ?",
                MAX_PARKING_PER_HOUSEHOLD);
        log.info("세대수 맞춤: 채움 {}, 바꿈 {}, 주차대수 비움 {}", filled, replaced, parkingCleared);
        return new Result(filled, replaced, parkingCleared);
    }
}

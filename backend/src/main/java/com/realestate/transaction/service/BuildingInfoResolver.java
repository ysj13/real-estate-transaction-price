package com.realestate.transaction.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 건물의 세대수·동수·주차대수·사용승인일·용적률·건폐율을 정한다. building 의 이 값들을 고치는 곳은 여기 하나뿐이다.
 * <p>
 * 받아 오는 기능은 출처별 테이블에만 넣는다: 건축물대장은 building_register, 평형은 building_area_type, K-apt 는 kapt_complex.
 * 그 적재가 끝날 때마다 {@link #resolve()} 를 불러 모든 건물의 값을 아래 순서로 다시 고른다.
 * 어느 적재를 먼저 돌리든, 몇 번을 돌리든 결과가 같다.
 * <table>
 *   <caption>항목별로 값을 고르는 순서</caption>
 *   <tr><th>항목</th><th>순서 (출처)</th></tr>
 *   <tr><td>세대수</td><td>대장 세대수(REGISTER) → 평형별 세대수 합(AREA_TYPE) → 대장 동별 세대수를 나눈 값(REGISTER_DONG) → K-apt(KAPT)</td></tr>
 *   <tr><td>동수·주차대수·사용승인일</td><td>대장(REGISTER) → K-apt(KAPT)</td></tr>
 *   <tr><td>용적률·건폐율</td><td>대장</td></tr>
 * </table>
 * 믿지 않는 값:
 * <ul>
 *   <li>대장 세대수가 평형별 세대수 합의 3분의 1에도 못 미치면 대장에 잘못 적힌 값으로 보고 합을 쓴다 (예: 441세대 단지에 2세대).</li>
 *   <li>세대당 5대를 넘는 주차대수는 쓰지 않는다 (면적이나 주변 단지 합계가 적힌 경우).</li>
 * </ul>
 * 어느 출처에도 없는 항목은 비운다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BuildingInfoResolver {

    /** 평형별 세대수 합이 대장 세대수의 이 배수 이상이면 대장 세대수를 믿지 않는다 */
    static final int AREA_TYPE_OVERRIDE_RATIO = 3;
    static final int MAX_PARKING_PER_HOUSEHOLD = 5;

    private static final String SQL = """
            with candidate as (
                select b.id,
                       r.household_count as register_households,
                       coalesce(r.is_split_by_dong, false) as split_by_dong,
                       a.households as area_households,
                       nullif(greatest(k.household_count, 0), 0) as kapt_households,
                       r.dong_count as register_dongs,
                       nullif(greatest(k.dong_count, 0), 0) as kapt_dongs,
                       r.parking_count as register_parking,
                       nullif(greatest(k.parking_count, 0), 0) as kapt_parking,
                       r.approved_date as register_approved,
                       k.approved_date as kapt_approved,
                       r.floor_area_ratio,
                       r.building_coverage_ratio
                from building b
                left join building_register r on r.building_id = b.id
                left join (
                    select building_id, nullif(sum(household_count), 0) as households
                    from building_area_type group by building_id
                ) a on a.building_id = b.id
                left join kapt_complex k on k.building_id = b.id
            ), household as (
                select c.*,
                       case when register_households is not null and not split_by_dong
                                 and not coalesce(area_households >= register_households * %d, false) then 'REGISTER'
                            when area_households is not null then 'AREA_TYPE'
                            when register_households is not null then 'REGISTER_DONG'
                            when kapt_households is not null then 'KAPT'
                       end as households_source
                from candidate c
            ), counted as (
                select h.*,
                       case households_source when 'AREA_TYPE' then area_households
                                              when 'KAPT' then kapt_households
                                              else register_households end as households
                from household h
            ), resolved as (
                select c.id, c.households, c.households_source,
                       coalesce(register_dongs, kapt_dongs) as dongs,
                       case when register_dongs is not null then 'REGISTER' when kapt_dongs is not null then 'KAPT' end as dongs_source,
                       coalesce(p.register_parking, p.kapt_parking) as parking,
                       case when p.register_parking is not null then 'REGISTER' when p.kapt_parking is not null then 'KAPT' end
                           as parking_source,
                       coalesce(register_approved, kapt_approved) as approved,
                       case when register_approved is not null then 'REGISTER' when kapt_approved is not null then 'KAPT' end
                           as approved_source,
                       c.floor_area_ratio, c.building_coverage_ratio
                from counted c
                cross join lateral (
                    select case when c.households is null or c.register_parking <= c.households::bigint * %d
                                then c.register_parking end as register_parking,
                           case when c.households is null or c.kapt_parking <= c.households::bigint * %d
                                then c.kapt_parking end as kapt_parking
                ) p
            )
            update building b
            set household_count = v.households, household_count_source = v.households_source,
                dong_count = v.dongs, dong_count_source = v.dongs_source,
                parking_count = v.parking, parking_count_source = v.parking_source,
                approved_date = v.approved, approved_date_source = v.approved_source,
                floor_area_ratio = v.floor_area_ratio, building_coverage_ratio = v.building_coverage_ratio
            from resolved v
            where v.id = b.id
              and (b.household_count, b.household_count_source, b.dong_count, b.dong_count_source,
                   b.parking_count, b.parking_count_source, b.approved_date, b.approved_date_source,
                   b.floor_area_ratio, b.building_coverage_ratio)
                  is distinct from
                  (v.households, v.households_source, v.dongs, v.dongs_source,
                   v.parking, v.parking_source, v.approved, v.approved_source,
                   v.floor_area_ratio, v.building_coverage_ratio)
            """.formatted(AREA_TYPE_OVERRIDE_RATIO, MAX_PARKING_PER_HOUSEHOLD, MAX_PARKING_PER_HOUSEHOLD);

    private final JdbcTemplate jdbcTemplate;

    /** @return 값이 바뀐 건물 수 */
    public int resolve() {
        int changed = jdbcTemplate.update(SQL);
        log.info("건물 기본정보 다시 계산: {}개 바뀜", changed);
        return changed;
    }
}

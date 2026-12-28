package com.realestate.transaction.building;

import com.realestate.transaction.building.ComplexParcelGroups.Member;
import com.realestate.transaction.building.ComplexParcelGroups.Parcel;
import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.jdbc.CopyRows;
import java.sql.PreparedStatement;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;
import org.springframework.stereotype.Repository;

/**
 * 건물 적재의 SQL. 대장 원본(register_*)을 임시 테이블에 건물 단위로 모은 뒤 building, building_parcel,
 * building_area_type 에 반영한다. 부르는 순서와 트랜잭션은 {@link BuildingLoader} 가 정한다.
 * 임시 테이블(stage_*)은 한 트랜잭션 안에서만 살아 있다.
 * <p>
 * 칸마다 값을 가져오는 곳:
 * <ul>
 *   <li>이름: 대표 필지의 총괄표제부 건물명이 먼저다 (여럿이면 연면적이 가장 큰 줄, 연면적이 같으면 대장 관리번호가 작은 줄).
 *       없으면 그 주거 형태의 호가 있는 동의 표제부 건물명 가운데 가장 흔한 값.</li>
 *   <li>법정동 이름: 대장의 대지위치에서 시도·시군구와 지번을 뺀 부분 가운데 그 법정동에서 가장 흔한 값.
 *       이름을 찾지 못한 법정동의 건물은 만들지 않고 수를 센다.</li>
 *   <li>지번: 대표 필지 번호에서 만든다. 산이면 앞에 산이 붙는다. 대장 원본은 대지나 산이고 본번이 있는 필지에만
 *       필지 번호를 만들므로 필지 번호가 있으면 지번도 있다.</li>
 *   <li>도로명 주소: 대표 필지에서 그 주거 형태의 호가 있는 동의 표제부 값 가운데 가장 흔한 값.</li>
 *   <li>사용승인일, 최고 층수: 그 주거 형태의 호가 있는 동의 표제부에서 가장 이른 날, 가장 큰 지상 층수.
 *       호는 집합건축물에만 있으므로 같은 필지의 일반건축물 표제부는 보지 않는다.</li>
 *   <li>세대수: 그 주거 형태인 호의 수. 동수: 그 주거 형태의 호가 있는 동의 수.</li>
 *   <li>주차대수: 필지마다 총괄표제부 값, 없으면 표제부의 합을 구해 건물의 필지를 더한다.
 *       세대당 5대를 넘으면 동마다 단지 전체 값을 적은 대장이라 믿을 수 없어 비운다.</li>
 *   <li>용적률, 건폐율: 대표 필지의 총괄표제부 값(이름을 가져온 그 줄), 없으면 표제부 값. 말이 안 되는 값은 비운다.</li>
 *   <li>필지: 호가 있는 필지와 대장의 부속지번. 부속지번이 그 주거 형태로 이미 다른 건물의 필지이거나
 *       두 건물이 같이 적은 것이면 넣지 않는다.</li>
 *   <li>평형: 전용면적(소수 둘째 자리)마다 한 줄. 공급면적은 그 평형에서 호가 가장 많은 값.</li>
 * </ul>
 * 여기까지는 지금 대장의 호(말소일이 없는 줄)만 본다. 말소된 호로는 헐린 건물(closed_building)을 따로 만든다
 * ({@link #replaceClosedBuildings}).
 */
@Slf4j
@Repository
@RequiredArgsConstructor
class BuildingStore {

    private static final int FETCH_SIZE = 10_000;
    /**
     * 전유부 호의 용도 코드로 주거 형태를 정하는 식과 그 코드 목록. 주거 형태 이름은 HousingType 의 이름과 같아야 하고,
     * 코드 목록은 RegisterSourceLoader.HOUSING_UNIT_CODES 와 같이 바뀌어야 한다
     */
    private static final String HOUSING_TYPE_OF_UNIT =
            "case main_purpose_code when '02001' then 'APT' when '14202' then 'OFFI' else 'ROW' end";
    private static final String HOUSING_UNIT_CODES = "'02001', '02002', '02003', '14202'";

    private final JdbcTemplate jdbcTemplate;

    /** 임시 테이블은 커밋할 때 없어지지만, 바깥 트랜잭션 안에서 두 번 돌면 앞의 것이 남아 있어서 먼저 지운다. */
    void dropStaging() {
        jdbcTemplate.execute("""
                drop table if exists stage_parcel_group, stage_unit, stage_member, stage_building, stage_title,
                                     stage_detail, stage_road, stage_lot, stage_road_address, stage_dong, stage_area_type, stage_closed_unit
                """);
    }

    /** 지금 대장의 전유부에서 주거 형태가 있는 줄을 임시 테이블 stage_unit 에 모은다. */
    void stageUnits(String[] sigunguCodes) {
        jdbcTemplate.execute("set local work_mem = '256MB'");
        jdbcTemplate.update("""
                create temp table stage_unit on commit drop as
                select pnu, dong_name, %s as housing_type, exclusive_area, supply_area, unit_count
                from register_unit_area
                where main_purpose_code in (%s) and closed_date is null
                  and sigungu_code = any(?)
                """.formatted(HOUSING_TYPE_OF_UNIT, HOUSING_UNIT_CODES), anyOf(sigunguCodes));
    }

    /** 대장에 그 주거 형태의 호가 있는 필지. 공동주택코드로 묶을 대상이다. {@link #stageUnits} 뒤에 부른다. */
    Set<Parcel> findTargetParcels() {
        Set<Parcel> parcels = new HashSet<>();
        jdbcTemplate.query(
                connection -> {
                    PreparedStatement statement = connection.prepareStatement(
                            "select distinct pnu, housing_type from stage_unit");
                    statement.setFetchSize(FETCH_SIZE);
                    return statement;
                },
                rows -> {
                    parcels.add(new Parcel(rows.getString(1), HousingType.valueOf(rows.getString(2))));
                });
        return parcels;
    }

    /**
     * 대장 원본을 건물 단위로 모아 임시 테이블에 둔다. 여기서는 building 을 고치지 않는다. {@link #stageUnits} 뒤에 부른다.
     *
     * @param members 같은 공동주택코드로 묶인 필지
     * @return 대장으로 만들 수 있는 건물 수. 법정동 이름을 찾지 못해 넣지 못할 건물도 센다
     */
    int stage(List<Member> members, String[] sigunguCodes) {
        stageParcelGroups(members);
        stageMembers();
        stageBuildings();
        stageTitles();
        stageLots();
        stageRoadAddressNames();
        stageLegalDongNames(sigunguCodes);
        return jdbcTemplate.queryForObject("select count(*) from stage_building", Integer.class);
    }

    /** 같은 공동주택코드로 묶인 필지와 그 묶음의 대표(가장 작은 필지 번호). */
    private void stageParcelGroups(List<Member> members) {
        jdbcTemplate.execute("""
                create temp table stage_parcel_group (
                    pnu varchar(19) not null, housing_type varchar(20) not null, root_pnu varchar(19) not null,
                    primary key (pnu, housing_type)) on commit drop
                """);
        jdbcTemplate.execute((ConnectionCallback<Void>) connection -> {
            try (CopyRows rows = new CopyRows(connection, "stage_parcel_group", "pnu, housing_type, root_pnu")) {
                for (Member member : members) {
                    rows.row(member.pnu(), member.housingType().name(), member.rootPnu());
                }
                rows.finish();
            }
            return null;
        });
    }

    /** 필지 + 주거 형태. 대장에 그 주거 형태의 호가 있는 필지마다 한 줄이다. */
    private void stageMembers() {
        jdbcTemplate.execute("""
                create temp table stage_member on commit drop as
                select p.pnu, p.housing_type, coalesce(g.root_pnu, p.pnu) as root_pnu, p.unit_count, p.dong_count
                from (
                    select pnu, housing_type, sum(unit_count)::int as unit_count, count(distinct dong_name)::int as dong_count
                    from stage_unit group by pnu, housing_type
                ) p
                left join stage_parcel_group g on g.pnu = p.pnu and g.housing_type = p.housing_type
                """);
        jdbcTemplate.execute("create index on stage_member (housing_type, root_pnu)");
        jdbcTemplate.execute("create index on stage_member (pnu, housing_type)");
    }

    /** 건물 한 줄. 대표 필지는 호가 가장 많은 필지다. */
    private void stageBuildings() {
        jdbcTemplate.execute("""
                create temp table stage_building on commit drop as
                select housing_type, root_pnu,
                       (array_agg(pnu order by unit_count desc nulls last, pnu))[1] as pnu,
                       nullif(sum(unit_count), 0)::int as household_count,
                       nullif(sum(dong_count), 0)::int as dong_count
                from stage_member group by housing_type, root_pnu
                """);
        jdbcTemplate.execute("create index on stage_building (housing_type, root_pnu)");
    }

    /**
     * 그 주거 형태의 호가 있는 동의 표제부 줄과, 거기서 고른 건물 단위 값(stage_detail), 필지 단위 도로명 주소(stage_road).
     * 호는 집합건축물에만 있으므로 호가 있는 동에는 집합건축물 표제부만 잇는다.
     */
    private void stageTitles() {
        jdbcTemplate.execute("""
                create temp table stage_title on commit drop as
                select m.housing_type, m.root_pnu, t.pnu, t.building_name, t.road_address, t.approved_date, t.ground_floor_count
                from register_title t
                join (select distinct pnu, dong_name, housing_type from stage_unit) d
                     on d.pnu = t.pnu and d.dong_name = coalesce(t.dong_name, '') and t.is_collective
                join stage_member m on m.pnu = d.pnu and m.housing_type = d.housing_type
                """);
        jdbcTemplate.execute("create index on stage_title (housing_type, root_pnu)");

        jdbcTemplate.execute("""
                create temp table stage_detail on commit drop as
                select housing_type, root_pnu,
                       mode() within group (order by trim(building_name)) filter (where trim(building_name) <> '') as name,
                       min(approved_date) filter (where approved_date between date '1900-01-01' and current_date) as approved_date,
                       max(ground_floor_count) filter (where ground_floor_count > 0) as max_floor
                from stage_title group by housing_type, root_pnu
                """);

        jdbcTemplate.execute("""
                create temp table stage_road on commit drop as
                select housing_type, pnu, mode() within group (order by trim(road_address)) filter (where trim(road_address) <> '') as road_address
                from stage_title group by housing_type, pnu
                """);
    }

    /**
     * 대지 단위 값. 총괄표제부가 있으면 그 값, 없거나 비어 있으면 표제부.
     * 총괄표제부가 여럿이면 연면적이 가장 큰 줄이고, 연면적이 같으면 대장 관리번호가 작은 줄이다.
     */
    private void stageLots() {
        jdbcTemplate.execute("""
                create temp table stage_lot on commit drop as
                with recap as (
                    select pnu, sum(parking_count) as parking_count,
                           (array_agg(nullif(trim(building_name), '') order by total_floor_area desc nulls last, register_key))[1] as name,
                           (array_agg(floor_area_ratio order by total_floor_area desc nulls last, register_key))[1] as floor_area_ratio,
                           (array_agg(building_coverage_ratio order by total_floor_area desc nulls last, register_key))[1] as building_coverage_ratio
                    from register_recap_title where pnu in (select pnu from stage_member) group by pnu
                ), title as (
                    select pnu, sum(parking_count) as parking_count, max(floor_area_ratio) as floor_area_ratio, max(building_coverage_ratio) as building_coverage_ratio
                    from register_title where pnu in (select pnu from stage_member) group by pnu
                )
                select pnu, r.name,
                       coalesce(nullif(r.parking_count, 0), nullif(t.parking_count, 0)) as parking_count,
                       coalesce(nullif(r.floor_area_ratio, 0), nullif(t.floor_area_ratio, 0)) as floor_area_ratio,
                       coalesce(nullif(r.building_coverage_ratio, 0), nullif(t.building_coverage_ratio, 0)) as building_coverage_ratio
                from title t full join recap r using (pnu)
                """);
        jdbcTemplate.execute("create index on stage_lot (pnu)");
    }

    /** 필지마다 도로명주소 건물DB 의 시군구용 건물명 가운데 가장 흔한 값. 단지 전체의 이름이다. */
    private void stageRoadAddressNames() {
        jdbcTemplate.execute("""
                create temp table stage_road_address on commit drop as
                select pnu, mode() within group (order by sigungu_building_name) as name
                from road_address_building
                where pnu in (select pnu from stage_building) and sigungu_building_name is not null
                group by pnu
                """);
        jdbcTemplate.execute("create index on stage_road_address (pnu)");
    }

    /** 법정동 이름. 대지위치에서 시도·시군구와 지번을 뺀 부분 가운데 가장 흔한 값. */
    private void stageLegalDongNames(String[] sigunguCodes) {
        jdbcTemplate.update("""
                create temp table stage_dong on commit drop as
                select sigungu_code, legal_dong_code, mode() within group (order by name) as name
                from (
                    select r.sigungu_code, r.legal_dong_code,
                           trim(regexp_replace(substr(r.lot_address, length(t.name) + 2), '\\s*(블록|(산\\s*)?[0-9]+(-[0-9]+)?\\s*번지).*$', '')) as name
                    from register_title r
                    join collection_target t on t.sigungu_code = r.sigungu_code
                    where r.pnu is not null and starts_with(r.lot_address, t.name || ' ')
                      and r.sigungu_code = any(?)
                ) x
                where name <> ''
                group by sigungu_code, legal_dong_code
                """, anyOf(sigunguCodes));
    }

    /**
     * 건물 넣기. 있던 건물(주거 형태 + 대표 필지가 같은 줄)은 번호를 그대로 두고 값만 고친다.
     * 출처별 이름(총괄표제부, 표제부, 도로명주소)을 따로 적어 둔다. 보여 줄지는 DB 가 출처끼리 맞는지 보고 정한다 (display_name).
     * 이름(name)은 총괄표제부, 표제부, 도로명주소 건물명 순으로 있는 것을 쓴다.
     * 표제부 이름이 도로명주소 건물명으로 시작하고 더 길면(뒤에 동 이름 등이 붙은 것) 도로명주소 건물명을 쓴다. 빈칸은 견주지 않는다.
     * 세대당 5대를 넘는 주차대수는 동마다 단지 전체 값을 적은 대장이라 믿을 수 없어 비운다.
     *
     * @return 넣거나 고친 건물 수. 법정동 이름을 찾지 못한 건물은 빠진다
     */
    int upsertBuildings() {
        return jdbcTemplate.update("""
                insert into building (housing_type, pnu, recap_title_name, title_name, road_address_name, name, sigungu_code, legal_dong_code, legal_dong_name, jibun, road_address,
                                      approved_date, household_count, dong_count, max_floor, parking_count, floor_area_ratio, building_coverage_ratio)
                select b.housing_type, b.pnu, l.name, d.name, a.name,
                       coalesce(l.name,
                                case when length(replace(d.name, ' ', '')) > length(replace(a.name, ' ', ''))
                                          and starts_with(replace(d.name, ' ', ''), replace(a.name, ' ', '')) then a.name else d.name end,
                                a.name),
                       substr(b.pnu, 1, 5), substr(b.pnu, 6, 5), g.name,
                       case substr(b.pnu, 11, 1) when '2' then '산' else '' end || substr(b.pnu, 12, 4)::int
                           || case when substr(b.pnu, 16, 4)::int > 0 then '-' || substr(b.pnu, 16, 4)::int else '' end,
                       r.road_address, d.approved_date, b.household_count, b.dong_count, d.max_floor,
                       case when p.parking_count <= b.household_count * 5 then p.parking_count end,
                       case when l.floor_area_ratio between 0.01 and 1500 then round(l.floor_area_ratio, 2) end,
                       case when l.building_coverage_ratio between 0.01 and 100 then round(l.building_coverage_ratio, 2) end
                from stage_building b
                join stage_dong g on g.sigungu_code = substr(b.pnu, 1, 5) and g.legal_dong_code = substr(b.pnu, 6, 5)
                left join stage_detail d on d.housing_type = b.housing_type and d.root_pnu = b.root_pnu
                left join stage_road r on r.housing_type = b.housing_type and r.pnu = b.pnu
                left join stage_lot l on l.pnu = b.pnu
                left join stage_road_address a on a.pnu = b.pnu
                left join (
                    select m.housing_type, m.root_pnu, sum(s.parking_count)::int as parking_count
                    from stage_member m join stage_lot s on s.pnu = m.pnu
                    group by m.housing_type, m.root_pnu
                ) p on p.housing_type = b.housing_type and p.root_pnu = b.root_pnu
                on conflict (housing_type, pnu) do update set
                    recap_title_name = excluded.recap_title_name, title_name = excluded.title_name,
                    road_address_name = excluded.road_address_name, name = excluded.name, sigungu_code = excluded.sigungu_code, legal_dong_code = excluded.legal_dong_code,
                    legal_dong_name = excluded.legal_dong_name, jibun = excluded.jibun, road_address = excluded.road_address,
                    approved_date = excluded.approved_date, household_count = excluded.household_count, dong_count = excluded.dong_count,
                    max_floor = excluded.max_floor, parking_count = excluded.parking_count,
                    floor_area_ratio = excluded.floor_area_ratio, building_coverage_ratio = excluded.building_coverage_ratio
                """);
    }

    /**
     * 대장에서 사라진 건물 지우기. 거래의 building_id 는 비고, 필지와 평형은 같이 지워진다.
     *
     * @return 지운 건물 수
     */
    int deleteMissingBuildings(String[] sigunguCodes) {
        return jdbcTemplate.update("""
                delete from building b
                where b.sigungu_code = any(?)
                  and not exists (select 1 from stage_building s where s.housing_type = b.housing_type and s.pnu = b.pnu)
                """, anyOf(sigunguCodes));
    }

    /**
     * 필지 다시 넣기. 호가 있는 필지를 넣은 뒤 대장의 부속지번을 더한다.
     * 그 주거 형태로 이미 다른 건물의 필지이거나 두 건물이 같이 적은 부속지번은 넣지 않는다.
     *
     * @return 넣은 필지 수
     */
    int replaceParcels(String[] sigunguCodes) {
        jdbcTemplate.update("""
                delete from building_parcel p using building b where b.id = p.building_id and b.sigungu_code = any(?)
                """, anyOf(sigunguCodes));
        int parcels = jdbcTemplate.update("""
                insert into building_parcel (pnu, housing_type, building_id)
                select m.pnu, m.housing_type, b.id
                from stage_member m
                join stage_building s on s.housing_type = m.housing_type and s.root_pnu = m.root_pnu
                join building b on b.housing_type = s.housing_type and b.pnu = s.pnu
                """);
        int attachedParcels = jdbcTemplate.update("""
                insert into building_parcel (pnu, housing_type, building_id)
                select a.attached_pnu, p.housing_type, min(p.building_id)
                from register_attached_parcel a
                join building_parcel p on p.pnu = a.pnu
                join building b on b.id = p.building_id and b.sigungu_code = any(?)
                where length(a.attached_pnu) = 19
                  and not exists (select 1 from building_parcel q where q.pnu = a.attached_pnu and q.housing_type = p.housing_type)
                group by a.attached_pnu, p.housing_type
                having count(distinct p.building_id) = 1
                """, anyOf(sigunguCodes));
        return parcels + attachedParcels;
    }

    /**
     * 평형 넣기. 건물과 전용면적이 같은 평형은 번호를 그대로 두고 값만 고친다 (거래가 평형 번호를 가리킨다).
     * 대장에서 사라진 평형은 지우고, 그 평형에 붙어 있던 거래는 평형이 빈다.
     *
     * @return 넣거나 고친 평형 수
     */
    int upsertAreaTypes(String[] sigunguCodes) {
        jdbcTemplate.update("""
                create temp table stage_area_type on commit drop as
                select building_id, exclusive_area,
                       (array_agg(supply_area order by unit_count desc, supply_area)
                            filter (where supply_area is not null))[1] as supply_area,
                       sum(unit_count)::int as household_count
                from (
                    select p.building_id, round(u.exclusive_area, 2) as exclusive_area,
                           case when round(u.supply_area, 2) > round(u.exclusive_area, 2) then round(u.supply_area, 2) end as supply_area,
                           sum(u.unit_count) as unit_count
                    from stage_unit u
                    join building_parcel p on p.pnu = u.pnu and p.housing_type = u.housing_type
                    where u.exclusive_area between 5 and 400
                    group by 1, 2, 3
                ) t
                group by building_id, exclusive_area
                """);
        jdbcTemplate.update("""
                delete from building_area_type t
                using building b
                where b.id = t.building_id and b.sigungu_code = any(?)
                  and not exists (select 1 from stage_area_type s
                                  where s.building_id = t.building_id and s.exclusive_area = t.exclusive_area)
                """, anyOf(sigunguCodes));
        return jdbcTemplate.update("""
                insert into building_area_type (building_id, exclusive_area, supply_area, household_count)
                select building_id, exclusive_area, supply_area, household_count from stage_area_type
                on conflict (building_id, exclusive_area) do update set
                    supply_area = excluded.supply_area, household_count = excluded.household_count
                """);
    }

    /**
     * 헐린 건물 다시 만들기. 말소된 호(말소일이 있는 전유부 줄)가 있는 필지 + 주거 형태마다 한 줄이다.
     * 말소일은 그 호들의 말소일 가운데 가장 늦은 날이고, 평형은 전용면적(소수 둘째 자리)마다 한 줄이다.
     * 있던 헐린 건물(필지 + 주거 형태가 같은 줄)은 번호를 그대로 두고 값만 고친다. 대장에서 사라진 것은 지우고,
     * 거기에 붙어 있던 거래는 건물이 빈다. 공동주택코드로 묶지 않고 부속지번도 보지 않는다 (지금 있는 단지의 자료다).
     *
     * @return 넣거나 고친 헐린 건물 수
     */
    int replaceClosedBuildings(String[] sigunguCodes) {
        jdbcTemplate.update("""
                create temp table stage_closed_unit on commit drop as
                select pnu, %s as housing_type, round(exclusive_area, 2) as exclusive_area, unit_count, closed_date
                from register_unit_area
                where main_purpose_code in (%s) and closed_date is not null
                  and sigungu_code = any(?)
                """.formatted(HOUSING_TYPE_OF_UNIT, HOUSING_UNIT_CODES), anyOf(sigunguCodes));
        jdbcTemplate.update("""
                delete from closed_building c
                where left(c.pnu, 5) = any(?)
                  and not exists (select 1 from stage_closed_unit u where u.pnu = c.pnu and u.housing_type = c.housing_type)
                """, anyOf(sigunguCodes));
        int buildings = jdbcTemplate.update("""
                insert into closed_building (pnu, housing_type, closed_date, household_count)
                select pnu, housing_type, max(closed_date), sum(unit_count)
                from stage_closed_unit
                group by pnu, housing_type
                on conflict (pnu, housing_type) do update set
                    closed_date = excluded.closed_date, household_count = excluded.household_count
                """);
        jdbcTemplate.update("""
                delete from closed_building_area_type t
                using closed_building c
                where c.id = t.closed_building_id and left(c.pnu, 5) = any(?)
                """, anyOf(sigunguCodes));
        jdbcTemplate.update("""
                insert into closed_building_area_type (closed_building_id, exclusive_area)
                select distinct c.id, u.exclusive_area
                from stage_closed_unit u
                join closed_building c on c.pnu = u.pnu and c.housing_type = u.housing_type
                where u.exclusive_area between 5 and 400
                """);
        return buildings;
    }

    /**
     * 줄이 크게 바뀌었으니 조회 계획이 틀어지지 않게 통계를 새로 잡는다. 적재가 커밋된 뒤에 부른다.
     * 적재는 이미 끝났으므로 실패해도 예외를 내지 않고 경고만 남긴다.
     */
    void analyze() {
        try {
            for (String table : List.of("building", "building_parcel", "building_area_type", "closed_building",
                    "closed_building_area_type")) {
                jdbcTemplate.execute("analyze " + table);
            }
        } catch (DataAccessException e) {
            log.warn("건물 테이블의 통계를 새로 잡지 못했습니다", e);
        }
    }

    /** sql 의 any(?) 한 자리에 시군구 코드를 넣는다. */
    private static PreparedStatementSetter anyOf(String[] sigunguCodes) {
        return statement -> statement.setArray(1, statement.getConnection().createArrayOf("varchar", sigunguCodes));
    }
}

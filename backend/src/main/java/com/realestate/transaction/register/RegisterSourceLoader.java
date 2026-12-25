package com.realestate.transaction.register;

import com.realestate.transaction.jdbc.CopyRows;
import com.realestate.transaction.job.SingleRun;
import jakarta.annotation.PreDestroy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 건축HUB 대용량 제공 파일(건축물대장) 네 개와 폐쇄말소대장의 전유공용면적 파일을 받은 그대로 register_* 테이블에 넣는다.
 * <ul>
 *   <li>폴더에 recap-title.zip, title.zip, exclusive-area.zip, attached-jibun.zip 이 모두 있고,
 *       그 아래 closed 폴더에 폐쇄말소대장의 exclusive-area.zip 이 있어야 한다.</li>
 *   <li>폐쇄말소대장에서는 말소된 호만 읽어 전유부 묶음에 말소일(closed_date)과 함께 넣는다. 헐린 건물을 만드는 데 쓴다.</li>
 *   <li>수집 대상 시군구(collection_target)의 줄만 읽고, 그 가운데 주거 필지의 줄만 넣는다.
 *       주거 필지는 주택 호(아파트·연립·다세대)나 오피스텔 호가 있는 필지와,
 *       주용도가 단독주택·공동주택인 건물이 있는 필지다.</li>
 *   <li>전유공용면적은 호마다 넣지 않고 필지·동·용도·전용면적으로 묶어 넣는다.</li>
 *   <li>파일을 임시 테이블에 COPY 로 흘려 넣고 SQL 로 고르고 묶는다. 호별 면적을 메모리에 모으지 않는다.</li>
 *   <li>대상 시군구의 줄을 모두 지우고 다시 넣는다. 한 트랜잭션이라 도중에 멈추면 아무것도 바뀌지 않고,
 *       여러 번 돌려도 결과가 같다.</li>
 * </ul>
 * building 은 건드리지 않는다. 이 테이블을 읽어 건물을 만드는 일은 BuildingLoader 가 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RegisterSourceLoader {

    static final String RECAP_TITLE_FILE = "recap-title.zip";
    static final String TITLE_FILE = "title.zip";
    static final String UNIT_FILE = "exclusive-area.zip";
    static final String ATTACHED_PARCEL_FILE = "attached-jibun.zip";
    /** 폐쇄말소대장의 전유공용면적 파일. 대장 파일 폴더 아래 closed 폴더에 있다 */
    static final String CLOSED_UNIT_FILE = "closed/" + UNIT_FILE;
    private static final List<String> FILES =
            List.of(RECAP_TITLE_FILE, TITLE_FILE, UNIT_FILE, ATTACHED_PARCEL_FILE, CLOSED_UNIT_FILE);

    private static final List<String> TABLES =
            List.of("register_recap_title", "register_title", "register_unit_area", "register_attached_parcel");

    /** 주거 타입을 정하는 전유부 용도 코드. 아파트, 연립주택, 다세대주택, 오피스텔 */
    private static final String HOUSING_UNIT_CODES = "'02001', '02002', '02003', '14202'";
    /** 표제부·총괄표제부의 주용도가 단독주택·공동주택인 줄을 고르는 조건 */
    private static final String RESIDENTIAL_PURPOSE = "(main_purpose_code like '01%' or main_purpose_code like '02%')";
    private static final long LOG_EVERY_LINES = 10_000_000;

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    private final SingleRun job = new SingleRun("register-source-loader");
    private volatile Progress progress = new Progress(null, 0, 0, 0, 0, 0, null);

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param step            지금 하는 일. 끝났으면 null
     * @param linesRead       지금 읽는 파일에서 읽은 줄 수 (끝났으면 모든 파일의 합)
     * @param recapTitles     넣은 총괄표제부 줄 수
     * @param titles          넣은 표제부 줄 수
     * @param unitAreas       넣은 전유부 묶음 줄 수
     * @param attachedParcels 넣은 부속지번 줄 수
     * @param stopReason      멈춘 이유. 도는 중이면 null
     */
    public record Progress(String step, long linesRead, int recapTitles, int titles, int unitAreas, int attachedParcels,
                           String stopReason) {
    }

    /**
     * @param directory 대장 파일이 있는 폴더
     * @return 새로 시작했으면 true, 이미 돌고 있으면 false
     * @throws IllegalArgumentException 폴더에 파일이 하나라도 없을 때
     */
    public boolean start(Path directory) {
        for (String file : FILES) {
            if (!Files.isRegularFile(directory.resolve(file))) {
                throw new IllegalArgumentException("파일이 없습니다: " + directory.resolve(file));
            }
        }
        return job.start(() -> {
            try {
                run(directory);
            } catch (RuntimeException e) {
                log.error("대장 원본 적재가 예상하지 못한 오류로 멈췄습니다", e);
                progress = new Progress(null, progress.linesRead(), 0, 0, 0, 0,
                        "예상하지 못한 오류: " + e.getClass().getSimpleName() + " (넣은 것 없음)");
            }
        });
    }

    public void requestStop() {
        job.requestStop();
    }

    public boolean isRunning() {
        return job.isRunning();
    }

    public Progress progress() {
        return progress;
    }

    void run(Path directory) {
        run(directory, new HashSet<>(
                jdbcTemplate.queryForList("select sigungu_code from collection_target", String.class)));
    }

    /**
     * 한 트랜잭션으로 넣는다. 테스트처럼 바깥에서 트랜잭션을 잡고 있으면 거기에 합류한다.
     *
     * @param sigunguCodes 넣을 시군구. 이 시군구의 줄을 지우고 다시 넣는다
     */
    void run(Path directory, Set<String> sigunguCodes) {
        boolean finished = Boolean.TRUE.equals(transactionTemplate.execute(status -> {
            boolean done = load(directory, sigunguCodes);
            if (!done) {
                status.setRollbackOnly();
            }
            return done;
        }));
        // 통계는 적재가 커밋된 뒤에 잡는다. 테스트처럼 바깥 트랜잭션 안에서 돌았으면 아직 커밋되지 않았으므로 잡지 않는다
        if (finished && !TransactionSynchronizationManager.isActualTransactionActive()) {
            analyze();
        }
    }

    /** @return 끝까지 했으면 true, 중지 요청으로 멈췄으면 false */
    private boolean load(Path directory, Set<String> sigunguCodes) {
        createStaging();
        long lines = 0;
        lines += copy(directory.resolve(RECAP_TITLE_FILE), "총괄표제부 읽는 중", 10,
                "stage_register_recap_title", RegisterSourceRows.RECAP_TITLE_COLUMNS, sigunguCodes,
                RegisterSourceRows::recapTitle);
        lines += copy(directory.resolve(TITLE_FILE), "표제부 읽는 중", 8,
                "stage_register_title", RegisterSourceRows.TITLE_COLUMNS, sigunguCodes, RegisterSourceRows::title);
        lines += copy(directory.resolve(ATTACHED_PARCEL_FILE), "부속지번 읽는 중", 8,
                "stage_register_attached_parcel", RegisterSourceRows.ATTACHED_PARCEL_COLUMNS, sigunguCodes,
                RegisterSourceRows::attachedParcel);
        lines += copy(directory.resolve(UNIT_FILE), "전유공용면적 읽는 중", 8,
                "stage_register_unit", RegisterSourceRows.UNIT_COLUMNS, sigunguCodes, RegisterSourceRows::unit);
        lines += copy(directory.resolve(CLOSED_UNIT_FILE), "폐쇄말소대장 전유공용면적 읽는 중", 8 + RegisterSourceRows.CLOSED_COLUMNS,
                "stage_register_unit", RegisterSourceRows.UNIT_COLUMNS, sigunguCodes, RegisterSourceRows::closedUnit);
        if (job.stopRequested()) {
            progress = new Progress(null, lines, 0, 0, 0, 0, "중지 요청으로 멈춤 (넣은 것 없음)");
            return false;
        }

        progress = new Progress("호별 면적을 묶는 중", lines, 0, 0, 0, 0, null);
        jdbcTemplate.execute("set local work_mem = '256MB'");
        stageResidentialParcels();

        progress = new Progress("테이블에 넣는 중", lines, 0, 0, 0, 0, null);
        String[] codes = sigunguCodes.toArray(String[]::new);
        for (String table : TABLES) {
            jdbcTemplate.update("delete from " + table + " where sigungu_code = any(?)",
                    ps -> ps.setArray(1, ps.getConnection().createArrayOf("varchar", codes)));
        }
        int recapTitles = jdbcTemplate.update(insertRegister("register_recap_title", RegisterSourceRows.RECAP_TITLE_COLUMNS));
        int titles = jdbcTemplate.update(insertRegister("register_title", RegisterSourceRows.TITLE_COLUMNS));
        // 주택 호나 오피스텔 호가 있는 필지만 넣는다. 그 필지의 상가 호도 같이 넣어야 주상복합을 가릴 수 있다.
        // 지금 있는 호와 말소된 호는 따로 본다. 말소된 주택 호만 있는 필지의 지금 상가 호는 넣지 않는다.
        int unitAreas = jdbcTemplate.update("""
                insert into register_unit_area (sigungu_code, pnu, dong_name, main_purpose_code, main_purpose_name,
                                                exclusive_area, unit_count, supply_area, closed_date)
                select min(sigungu_code), pnu, dong_name, coalesce(purpose_code, ''), coalesce(min(purpose_name), ''),
                       exclusive_area, count(*), round(avg(exclusive_area + common_area), 2), closed_date
                  from stage_register_ho
                 where (pnu, closed_date is null) in (select pnu, closed_date is null from stage_register_ho
                                                       where purpose_code in (%s))
                 group by pnu, dong_name, coalesce(purpose_code, ''), exclusive_area, closed_date
                """.formatted(HOUSING_UNIT_CODES));
        int attachedParcels = jdbcTemplate.update("""
                insert into register_attached_parcel (register_key, sigungu_code, pnu, attached_pnu)
                select distinct on (register_key, attached_pnu) register_key, sigungu_code, pnu, attached_pnu
                  from stage_register_attached_parcel
                 where pnu in (select pnu from stage_residential_parcel)
                 order by register_key, attached_pnu, pnu, sigungu_code
                """);
        progress = new Progress(null, lines, recapTitles, titles, unitAreas, attachedParcels, "끝까지 처리함");
        log.info("대장 원본 적재 끝: 총괄표제부 {}, 표제부 {}, 전유부 묶음 {}, 부속지번 {}",
                recapTitles, titles, unitAreas, attachedParcels);
        return true;
    }

    /**
     * 줄이 크게 바뀌었으니 조회 계획이 틀어지지 않게 통계를 새로 잡는다. 적재가 커밋된 뒤에 부른다.
     * 적재는 이미 끝났으므로 실패해도 예외를 내지 않고 경고만 남긴다.
     */
    private void analyze() {
        try {
            for (String table : TABLES) {
                jdbcTemplate.execute("analyze " + table);
            }
        } catch (DataAccessException e) {
            log.warn("대장 원본 테이블의 통계를 새로 잡지 못했습니다", e);
        }
    }

    /** 임시 테이블의 전유부 줄을 호 단위로 묶고(stage_register_ho), 주거 필지를 고른다(stage_residential_parcel). */
    private void stageResidentialParcels() {
        // 호 하나에 줄이 여럿이다 (전유 한 줄 + 주거공용 여러 줄). 호마다 전용면적, 주거공용면적, 용도를 정한다.
        // 말소일이 다르면 다른 호다. 헐고 다시 지은 필지에는 같은 동·호 이름이 지금 대장과 폐쇄말소대장에 다 있다.
        // 전유 줄이 여럿이면 가장 넓은 줄의 용도를 그 호의 용도로 본다. 넓이가 같으면 용도 코드가 작은 줄이다
        // (순서를 끝까지 정해 두지 않으면 같은 파일을 다시 넣을 때마다 호의 용도가 달라진다).
        jdbcTemplate.execute("""
                create temp table stage_register_ho on commit drop as
                select min(sigungu_code) as sigungu_code, pnu, dong_name, ho_name, closed_date,
                       round(sum(area) filter (where is_exclusive), 4) as exclusive_area,
                       coalesce(sum(area) filter (where not is_exclusive), 0) as common_area,
                       (array_agg(purpose_code order by area desc, purpose_code, purpose_name) filter (where is_exclusive))[1] as purpose_code,
                       (array_agg(purpose_name order by area desc, purpose_code, purpose_name) filter (where is_exclusive))[1] as purpose_name
                  from stage_register_unit
                 group by pnu, dong_name, ho_name, closed_date
                having count(*) filter (where is_exclusive) > 0
                """);
        jdbcTemplate.execute("""
                create temp table stage_residential_parcel on commit drop as
                select pnu from stage_register_ho where purpose_code in (%1$s) and closed_date is null
                 union
                select pnu from stage_register_title
                 where pnu is not null and %2$s
                 union
                select pnu from stage_register_recap_title
                 where pnu is not null and %2$s
                """.formatted(HOUSING_UNIT_CODES, RESIDENTIAL_PURPOSE));
        jdbcTemplate.execute("create index on stage_residential_parcel (pnu)");
        jdbcTemplate.execute("analyze stage_residential_parcel");
    }

    /** 주거 필지의 줄만 넣는다. 관리번호가 같은 줄이 둘 있으면 칸 값을 차례로 견줘 앞서는 하나만 넣는다 (다시 넣어도 같은 줄이 남는다). */
    private static String insertRegister(String table, String columns) {
        return """
                insert into %1$s (%2$s)
                select distinct on (register_key) %2$s
                  from stage_%1$s
                 where pnu in (select pnu from stage_residential_parcel)
                    or %3$s
                 order by %2$s
                """.formatted(table, columns, RESIDENTIAL_PURPOSE);
    }

    /**
     * 파일에서 대상 시군구의 줄만 골라 임시 테이블에 흘려 넣는다.
     *
     * @param sigunguColumn 파일에서 시군구 코드가 있는 열 위치
     * @return 읽은 줄 수
     */
    private long copy(Path file, String step, int sigunguColumn, String table, String columns,
                      Set<String> sigunguCodes, Function<String[], String[]> convert) {
        if (job.stopRequested()) {
            return 0;
        }
        progress = new Progress(step, 0, 0, 0, 0, 0, null);
        return jdbcTemplate.execute((ConnectionCallback<Long>) connection -> {
            try (CopyRows rows = new CopyRows(connection, table, columns)) {
                long[] count = {0};
                long lines = RegisterFileReader.readEach(file, c -> {
                    if (++count[0] % LOG_EVERY_LINES == 0) {
                        progress = new Progress(step, count[0], 0, 0, 0, 0, null);
                        log.info("{} {}줄", step, count[0]);
                    }
                    if (c.length > sigunguColumn && sigunguCodes.contains(c[sigunguColumn])) {
                        String[] row = convert.apply(c);
                        if (row != null) {
                            rows.row(row);
                        }
                    }
                    return !job.stopRequested();
                });
                rows.finish();
                log.info("{} 끝: 읽은 줄 {}, 고른 줄 {}", step, lines, rows.rows());
                return lines;
            }
        });
    }

    private void createStaging() {
        // 임시 테이블은 커밋할 때 없어지지만, 바깥 트랜잭션 안에서 두 번 돌면 앞의 것이 남아 있다
        jdbcTemplate.execute("""
                drop table if exists stage_register_recap_title, stage_register_title, stage_register_attached_parcel,
                                     stage_register_unit, stage_register_ho, stage_residential_parcel
                """);
        jdbcTemplate.execute("create temp table stage_register_recap_title on commit drop as select * from register_recap_title with no data");
        jdbcTemplate.execute("create temp table stage_register_title on commit drop as select * from register_title with no data");
        jdbcTemplate.execute("create temp table stage_register_attached_parcel on commit drop as select * from register_attached_parcel with no data");
        jdbcTemplate.execute("""
                create temp table stage_register_unit (
                    sigungu_code varchar(5), pnu varchar(19), dong_name varchar(200), ho_name varchar(200),
                    is_exclusive boolean, purpose_code varchar(5), purpose_name varchar(100), area numeric(14, 4),
                    closed_date date)
                    on commit drop
                """);
    }

    @PreDestroy
    void shutdown() {
        job.shutdown();
    }
}

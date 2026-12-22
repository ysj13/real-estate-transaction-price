package com.realestate.transaction.register;

import jakarta.annotation.PreDestroy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 건축HUB 대용량 제공 파일(건축물대장 부속지번)에서 단지의 나머지 필지를 읽어 building_parcel 에 넣는다.
 * <ul>
 *   <li>폴더에 attached-jibun.zip 이 있어야 한다.</li>
 *   <li>단지의 대표 지번 PNU 와 대지 위치가 같은 줄만 쓴다. 같은 PNU 를 여러 단지가 쓰면 건너뛴다.</li>
 *   <li>부속지번이 하나라도 있는 단지만 넣고, 그 단지는 대표 지번도 한 줄로 같이 넣는다 (경계를 합칠 때 쓴다).</li>
 *   <li>이미 있는 줄은 그대로 둔다. 여러 번 돌려도 결과가 같고, 받아 둔 필지 경계가 지워지지 않는다.</li>
 * </ul>
 * 필지 경계를 받고 단지 경계로 합치는 일은 {@code ParcelBoundaryRunner} 가 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttachedJibunLoader {

    static final String FILE = "attached-jibun.zip";
    /** 부속지번 한 줄의 열 수 */
    private static final int COLUMNS = 33;
    private static final int BATCH_SIZE = 1000;

    private final JdbcTemplate jdbcTemplate;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "attached-jibun-loader");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean stopRequested;
    private volatile Progress progress = new Progress(null, 0, 0, 0, 0, null);

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param step       지금 하는 일. 끝났으면 null
     * @param linesRead  지금까지 읽은 파일 줄 수
     * @param targets    대장에서 찾으려 한 단지 수
     * @param loaded     부속지번이 있어서 필지를 넣은 단지 수
     * @param parcels    그 단지들의 필지 수 (대표 지번 포함)
     * @param stopReason 멈춘 이유. 도는 중이면 null
     */
    public record Progress(String step, long linesRead, int targets, int loaded, int parcels, String stopReason) {
    }

    /**
     * @param directory 대장 파일이 있는 폴더
     * @return 새로 시작했으면 true, 이미 돌고 있으면 false
     * @throws IllegalArgumentException 폴더에 파일이 없을 때
     */
    public boolean start(Path directory) {
        if (!Files.isRegularFile(directory.resolve(FILE))) {
            throw new IllegalArgumentException("파일이 없습니다: " + directory.resolve(FILE));
        }
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        stopRequested = false;
        executor.submit(() -> {
            try {
                run(directory);
            } catch (RuntimeException e) {
                log.error("부속지번 적재가 예상하지 못한 오류로 멈췄습니다", e);
                Progress current = progress;
                progress = new Progress(null, current.linesRead(), current.targets(), current.loaded(), current.parcels(),
                        "예상하지 못한 오류: " + e.getClass().getSimpleName());
            } finally {
                running.set(false);
            }
        });
        return true;
    }

    public void requestStop() {
        stopRequested = true;
    }

    public boolean isRunning() {
        return running.get();
    }

    public Progress progress() {
        return progress;
    }

    void run(Path directory) {
        Map<String, Long> buildingByPnu = new HashMap<>();
        Map<String, Integer> usage = new HashMap<>();
        jdbcTemplate.query("select building_id, pnu from building_address where is_main and pnu is not null", rs -> {
            buildingByPnu.put(rs.getString("pnu"), rs.getLong("building_id"));
            usage.merge(rs.getString("pnu"), 1, Integer::sum);
        });
        buildingByPnu.keySet().removeIf(pnu -> usage.get(pnu) > 1);
        int targets = buildingByPnu.size();

        // 대표 지번 PNU → 부속지번 PNU 들
        Map<String, Set<String>> attached = new HashMap<>();
        long[] lines = {0};
        progress = new Progress("부속지번 읽는 중", 0, targets, 0, 0, null);
        RegisterFileReader.readEach(directory.resolve(FILE), columns -> {
            lines[0]++;
            if (columns.length < COLUMNS) {
                return !stopRequested;
            }
            String main = RegisterRows.pnuOf(columns[8], columns[9], columns[10], columns[11], columns[12]);
            if (main != null && buildingByPnu.containsKey(main)) {
                String pnu = RegisterRows.pnuOf(columns[23], columns[24], columns[25], columns[26], columns[27]);
                if (pnu != null && !pnu.equals(main)) {
                    attached.computeIfAbsent(main, key -> new LinkedHashSet<>()).add(pnu);
                }
            }
            return !stopRequested;
        });
        if (stopRequested) {
            progress = new Progress(null, lines[0], targets, 0, 0, "중지 요청으로 멈춤 (넣은 것 없음)");
            return;
        }

        progress = new Progress("필지를 넣는 중", lines[0], targets, 0, 0, null);
        List<Object[]> inserts = new ArrayList<>();
        int parcels = 0;
        for (Map.Entry<String, Set<String>> entry : attached.entrySet()) {
            Long buildingId = buildingByPnu.get(entry.getKey());
            inserts.add(new Object[] {buildingId, entry.getKey()});
            for (String pnu : entry.getValue()) {
                inserts.add(new Object[] {buildingId, pnu});
            }
            parcels += 1 + entry.getValue().size();
            if (inserts.size() >= BATCH_SIZE) {
                save(inserts);
            }
        }
        save(inserts);
        progress = new Progress(null, lines[0], targets, attached.size(), parcels, "끝까지 처리함");
        log.info("부속지번 적재 끝: 대상 {}, 부속지번 있는 단지 {}, 필지 {}", targets, attached.size(), parcels);
    }

    private void save(List<Object[]> inserts) {
        if (inserts.isEmpty()) {
            return;
        }
        jdbcTemplate.batchUpdate("""
                insert into building_parcel (building_id, pnu) values (?, ?)
                on conflict (building_id, pnu) do nothing
                """, inserts);
        inserts.clear();
    }

    @PreDestroy
    void shutdown() {
        stopRequested = true;
        executor.shutdownNow();
    }
}

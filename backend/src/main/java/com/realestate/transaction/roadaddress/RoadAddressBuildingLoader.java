package com.realestate.transaction.roadaddress;

import com.realestate.transaction.jdbc.CopyRows;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 건물DB 전체분 파일을 road_address_building 에 넣는다.
 * 수집 대상 시군구(collection_target)의 줄만 넣고, 그 시군구에 있던 줄은 모두 지우고 다시 넣는다.
 * building 은 건드리지 않는다. 건물 이름에 반영하려면 건물을 다시 만든다 (BuildingLoader).
 */
@Service
@RequiredArgsConstructor
public class RoadAddressBuildingLoader {

    private final JdbcTemplate jdbcTemplate;

    /** 넣은 결과. files 는 읽은 건물 파일(시도) 수, count 는 넣은 줄 수다. */
    public record Result(int files, long count) {
    }

    /**
     * 한 트랜잭션이라 중간에 실패하면 아무것도 바뀌지 않는다. 수도권 250만 줄에 30초쯤 걸린다.
     *
     * @throws IllegalArgumentException 파일이 없거나 건물DB 파일이 아닐 때
     */
    @Transactional
    public Result load(Path zip) {
        return load(zip, new HashSet<>(jdbcTemplate.queryForList("select sigungu_code from collection_target", String.class)));
    }

    /** @param sigunguCodes 넣을 시군구. 이 시군구의 줄을 지우고 다시 넣는다 */
    @Transactional
    public Result load(Path zip, Set<String> sigunguCodes) {
        if (!Files.isRegularFile(zip)) {
            throw new IllegalArgumentException("파일이 없습니다: " + zip);
        }
        jdbcTemplate.update("delete from road_address_building where sigungu_code = any(?)",
                ps -> ps.setArray(1, ps.getConnection().createArrayOf("varchar", sigunguCodes.toArray())));
        return jdbcTemplate.execute((ConnectionCallback<Result>) connection -> {
            try (CopyRows rows = new CopyRows(connection, "road_address_building",
                    "building_management_number, sigungu_code, pnu, register_building_name, detail_building_name, sigungu_building_name, is_apartment_house")) {
                int files = RoadAddressBuildingFileReader.readEach(zip, row -> {
                    if (sigunguCodes.contains(row.sigunguCode())) {
                        rows.row(row.buildingManagementNumber(), row.sigunguCode(), row.pnu(), row.registerBuildingName(),
                                row.detailBuildingName(), row.sigunguBuildingName(), row.apartmentHouse() ? "t" : "f");
                    }
                });
                if (files == 0) {
                    throw new IllegalArgumentException("건물DB 파일이 아닙니다 (build_*.txt 가 없음): " + zip);
                }
                rows.finish();
                return new Result(files, rows.rows());
            }
        });
    }
}

package com.realestate.transaction.building;

import static com.realestate.transaction.building.ParcelShapeFileReaderTest.square;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.realestate.transaction.building.ParcelShapeFileReaderTest.Parcel;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 작은 연속지적도 파일을 임시 폴더에 만들어 개발 DB 의 건물에 좌표와 경계를 넣어 본다. 테스트가 끝나면 되돌린다.
 * 실제 자료와 섞이지 않게 없는 시군구 00000 의 건물 다섯을 둔다. 연속지적도 파일의 필지는 모두 시도 00 에 있다.
 * <ul>
 *   <li>아파트: 필지 둘(1번지, 2번지)이 맞닿아 있다. 대표 필지는 1번지</li>
 *   <li>다세대: 필지 하나(3번지)가 파일에 두 레코드로 나뉘어 나온다</li>
 *   <li>오피스텔: 필지(4번지)가 파일에 없다</li>
 *   <li>연립: 대표 필지(5번지)는 파일에 없고 다른 필지(6번지)만 파일에 있다</li>
 *   <li>시도에 걸친 연립: 대표 필지(7번지)는 파일에 있고, 다른 필지는 파일에 없는 시도 99 에 있다</li>
 * </ul>
 */
@SpringBootTest
@Transactional
class ParcelShapeLoaderTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String P1 = "0000000000100010000";
    private static final String P2 = "0000000000100020000";
    private static final String P3 = "0000000000100030000";
    private static final String P4 = "0000000000100040000";
    private static final String P5 = "0000000000100050000";
    private static final String P6 = "0000000000100060000";
    private static final String P7 = "0000000000100070000";
    /** 읽은 파일에 없는 시도(실제로도 없는 99)의 필지 */
    private static final String OTHER_SIDO = "9900000000100080000";
    private static final String NOT_BUILDING = "0000000000100090000";

    @Autowired
    private ParcelShapeLoader loader;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @TempDir
    private Path directory;

    private long apartmentId;
    private long rowHouseId;
    private long officetelId;
    private long otherParcelOnlyId;
    private long acrossSidoId;

    @BeforeEach
    void 건물과_연속지적도_파일을_만든다() throws IOException {
        apartmentId = building("APT", P1);
        parcel(P1, "APT", apartmentId);
        parcel(P2, "APT", apartmentId);
        rowHouseId = building("ROW", P3);
        parcel(P3, "ROW", rowHouseId);
        officetelId = building("OFFI", P4);
        parcel(P4, "OFFI", officetelId);
        otherParcelOnlyId = building("ROW", P5);
        parcel(P5, "ROW", otherParcelOnlyId);
        parcel(P6, "ROW", otherParcelOnlyId);
        acrossSidoId = building("ROW", P7);
        parcel(P7, "ROW", acrossSidoId);
        parcel(OTHER_SIDO, "ROW", acrossSidoId);

        // 원점(경도 127, 위도 38) 둘레에 한 변이 100m 인 정사각형 필지를 놓는다
        ParcelShapeFileReaderTest.zip(directory.resolve("AL_D002_00_20260101.zip"),
                new Parcel(P1, square(200_000, 600_000, 100)),
                new Parcel(P3, square(201_000, 600_000, 100)),
                new Parcel(NOT_BUILDING, square(205_000, 600_000, 100)),
                new Parcel(P2, square(200_100, 600_000, 100)),
                new Parcel(P3, square(201_100, 600_000, 100)),
                new Parcel(P6, square(202_000, 600_000, 100)),
                new Parcel(P7, square(203_000, 600_000, 100)));
    }

    @Test
    void 좌표는_필지를_합친_도형의_중심이고_경계는_그_합친_도형이다() {
        loader.run(directory);

        // 1번지와 2번지를 합친 도형은 원점에서 동쪽으로 0 ~ 200m, 북쪽으로 0 ~ 100m 다.
        // 가운데는 동쪽 100m, 북쪽 50m 로 경도 약 0.00114도, 위도 약 0.00045도다
        Map<String, Object> apartment = building(apartmentId);
        assertThat(((BigDecimal) apartment.get("latitude")).doubleValue()).isCloseTo(38.00045, within(0.00001));
        assertThat(((BigDecimal) apartment.get("longitude")).doubleValue()).isCloseTo(127.00114, within(0.00001));
        // 맞닿은 두 필지 사이의 선이 사라져 다각형 하나에 네 모서리(와 닫는 점)만 남는다
        JsonNode coordinates = JSON.readTree((String) apartment.get("boundary")).path("coordinates");
        assertThat(JSON.readTree((String) apartment.get("boundary")).path("type").asString()).isEqualTo("MultiPolygon");
        assertThat(coordinates).hasSize(1);
        assertThat(coordinates.path(0)).hasSize(1);
        assertThat(coordinates.path(0).path(0).size()).isLessThanOrEqualTo(7);

        assertThat(loader.progress().stopReason()).isEqualTo("끝까지 처리함");
        assertThat(loader.progress().recordsRead()).isEqualTo(7);
        // 1 · 2 · 3 · 6 · 7번지
        assertThat(loader.progress().matchedParcels()).isEqualTo(5);
        // 아파트, 다세대, 대표 필지가 파일에 없는 연립
        assertThat(loader.progress().filledBuildings()).isEqualTo(3);
        assertThat(loader.progress().discardedParcels()).isZero();
    }

    @Test
    void 같은_필지가_여러_레코드로_나오면_합쳐서_한_필지로_본다() {
        loader.run(directory);

        // 3번지는 원점에서 동쪽으로 1000 ~ 1200m. 두 레코드를 합친 도형의 가운데는 1100m 로 경도 약 0.01252도다
        Map<String, Object> rowHouse = building(rowHouseId);
        assertThat(((BigDecimal) rowHouse.get("latitude")).doubleValue()).isCloseTo(38.00045, within(0.00001));
        assertThat(((BigDecimal) rowHouse.get("longitude")).doubleValue()).isCloseTo(127.01252, within(0.00001));
        JsonNode coordinates = JSON.readTree((String) rowHouse.get("boundary")).path("coordinates");
        assertThat(coordinates).hasSize(1);
        assertThat(coordinates.path(0).path(0).size()).isLessThanOrEqualTo(7);
    }

    @Test
    void 대표_필지의_도형이_없어도_다른_필지의_도형으로_좌표와_경계가_생긴다() {
        loader.run(directory);

        // 6번지의 가운데는 원점에서 동쪽으로 2050m, 북쪽으로 50m. 경도로 약 0.02334도다
        Map<String, Object> otherParcelOnly = building(otherParcelOnlyId);
        assertThat(((BigDecimal) otherParcelOnly.get("latitude")).doubleValue()).isCloseTo(38.00045, within(0.00001));
        assertThat(((BigDecimal) otherParcelOnly.get("longitude")).doubleValue()).isCloseTo(127.02334, within(0.00001));
        assertThat(JSON.readTree((String) otherParcelOnly.get("boundary")).path("coordinates")).hasSize(1);
    }

    @Test
    void 읽은_시도_밖에_필지가_있는_건물은_건드리지_않는다() {
        fillWithOldValues(acrossSidoId);

        loader.run(directory);

        // 7번지의 도형은 파일에 있지만 시도 99 의 필지는 읽지 않았으므로 옛 값을 그대로 둔다
        Map<String, Object> acrossSido = building(acrossSidoId);
        assertThat(acrossSido.get("latitude")).isEqualTo(new BigDecimal("37.500000"));
        assertThat(acrossSido.get("longitude")).isEqualTo(new BigDecimal("127.500000"));
        assertThat((String) acrossSido.get("boundary")).contains("MultiPolygon");
    }

    @Test
    void 도형이_사라진_건물은_좌표와_경계가_비워진다() {
        fillWithOldValues(officetelId);

        loader.run(directory);

        Map<String, Object> officetel = building(officetelId);
        assertThat(officetel.get("latitude")).isNull();
        assertThat(officetel.get("longitude")).isNull();
        assertThat(officetel.get("boundary")).isNull();
    }

    @Test
    void 다시_돌려도_결과가_같다() {
        loader.run(directory);
        Map<String, Object> first = building(apartmentId);

        loader.run(directory);

        assertThat(building(apartmentId)).isEqualTo(first);
        assertThat(loader.progress().filledBuildings()).isEqualTo(3);
    }

    @Test
    void 폴더에_파일이_없으면_예외() {
        assertThatThrownBy(() -> loader.start(directory.resolve("없는 폴더")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("파일이 없습니다");
    }

    private long building(String housingType, String pnu) {
        return jdbcTemplate.queryForObject("""
                insert into building (housing_type, pnu, sigungu_code, legal_dong_code, legal_dong_name)
                values (?, ?, '00000', '00000', '시험동') returning id
                """, Long.class, housingType, pnu);
    }

    private void parcel(String pnu, String housingType, long buildingId) {
        jdbcTemplate.update("insert into building_parcel (pnu, housing_type, building_id) values (?, ?, ?)",
                pnu, housingType, buildingId);
    }

    /** 앞선 적재에서 좌표와 경계가 들어가 있던 것처럼 만든다. */
    private void fillWithOldValues(long buildingId) {
        jdbcTemplate.update("""
                update building
                set latitude = 37.5, longitude = 127.5,
                    boundary = cast('{"type":"MultiPolygon","coordinates":[]}' as jsonb)
                where id = ?
                """, buildingId);
    }

    private Map<String, Object> building(long id) {
        return jdbcTemplate.queryForMap(
                "select latitude, longitude, cast(boundary as text) as boundary from building where id = ?", id);
    }
}

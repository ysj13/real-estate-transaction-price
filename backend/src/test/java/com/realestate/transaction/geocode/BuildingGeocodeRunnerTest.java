package com.realestate.transaction.geocode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.realestate.transaction.geocode.BuildingGeocodeRunner.Target;
import com.realestate.transaction.geocode.VworldGeocodeClient.AddressType;
import com.realestate.transaction.geocode.VworldGeocodeClient.Point;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** 호출은 가짜로 바꾸고 저장은 개발 DB 에 한다. 테스트가 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class BuildingGeocodeRunnerTest {

    private static final Point POINT = new Point(new BigDecimal("37.500000"), new BigDecimal("127.000000"));

    @Autowired
    private BuildingGeocodeRunner geocodeRunner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private VworldGeocodeClient geocodeClient;

    private long buildingId;

    @BeforeEach
    void 테스트용_건물을_만든다() {
        buildingId = jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, sigungu_code, legal_dong_code, legal_dong_name, jibun, road_address)
                values ('APT', '테스트', '00000', '00000', '테스트동', '1-2', '테스트로 3')
                returning id
                """, Long.class);
    }

    @Test
    void 지번_주소로_찾으면_그_좌표를_넣는다() {
        given(geocodeClient.geocode("테스트시 테스트동 1-2", AddressType.PARCEL)).willReturn(Optional.of(POINT));

        String source = geocodeRunner.locate(target());

        assertThat(source).isEqualTo("VWORLD_PARCEL");
        assertThat(sourceInDb()).isEqualTo("VWORLD_PARCEL");
    }

    @Test
    void 지번으로_못_찾으면_도로명_주소로_찾는다() {
        given(geocodeClient.geocode("테스트시 테스트동 1-2", AddressType.PARCEL)).willReturn(Optional.empty());
        given(geocodeClient.geocode("테스트시 테스트로 3", AddressType.ROAD)).willReturn(Optional.of(POINT));

        String source = geocodeRunner.locate(target());

        assertThat(source).isEqualTo("VWORLD_ROAD");
        assertThat(sourceInDb()).isEqualTo("VWORLD_ROAD");
    }

    @Test
    void 둘_다_못_찾으면_행을_만들지_않는다() {
        given(geocodeClient.geocode("테스트시 테스트동 1-2", AddressType.PARCEL)).willReturn(Optional.empty());
        given(geocodeClient.geocode("테스트시 테스트로 3", AddressType.ROAD)).willReturn(Optional.empty());

        String source = geocodeRunner.locate(target());

        assertThat(source).isNull();
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from building_map where building_id = ?", Integer.class, buildingId)).isZero();
    }

    private Target target() {
        return new Target(buildingId, "테스트시", "테스트동", "1-2", "테스트로 3");
    }

    private String sourceInDb() {
        return jdbcTemplate.queryForObject(
                "select source from building_map where building_id = ?", String.class, buildingId);
    }
}

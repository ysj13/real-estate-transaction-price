package com.realestate.transaction.repository;

import com.realestate.transaction.domain.SubwayStation;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 지하철역 조회. */
public interface SubwayStationRepository extends JpaRepository<SubwayStation, Long> {

    /**
     * 한 지점에서 직선거리로 meters 안에 있는 역을 가까운 순으로 조회한다. 환승역은 노선마다 한 줄씩 온다.
     * 파일에 이름과 노선이 같은 줄이 여럿이면 가장 가까운 하나만 준다.
     * 거리는 지구를 반지름 6,371km 의 공으로 보고 두 좌표 사이를 잰 값이다 (하버사인 공식, 미터로 반올림).
     * 역이 천 개 남짓이라 모든 역과의 거리를 재고 거른다. 좌표가 없는 역은 뺀다.
     */
    @Query(nativeQuery = true, value = """
            select d.station_name as "stationName", d.line_name as "lineName", cast(round(min(d.meters)) as int) as "distanceMeters"
            from (
                select s.station_name, s.line_name,
                       6371000 * 2 * asin(sqrt(
                           power(sin(radians(s.latitude - :latitude) / 2), 2)
                           + cos(radians(:latitude)) * cos(radians(s.latitude)) * power(sin(radians(s.longitude - :longitude) / 2), 2)
                       )) as meters
                from subway_station s
                where s.latitude is not null and s.longitude is not null
            ) d
            where d.meters <= :meters
            group by d.station_name, d.line_name
            order by min(d.meters), d.station_name, d.line_name
            """)
    List<NearStationRow> findWithin(@Param("latitude") BigDecimal latitude, @Param("longitude") BigDecimal longitude,
                                    @Param("meters") int meters);

    /** findWithin 의 한 줄. */
    interface NearStationRow {
        String getStationName();

        String getLineName();

        Integer getDistanceMeters();
    }
}

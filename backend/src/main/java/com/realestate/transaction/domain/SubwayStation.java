package com.realestate.transaction.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 지하철역 한 줄 (역 하나의 노선 하나). 건물 가까이의 역을 찾는 데만 쓰므로 화면에 나가는 칸만 적는다.
 * 넣는 일은 적재 쪽이 SQL 로 하고, 테이블에는 파일에서 온 칸이 더 있다
 * (station_number, line_number, transfer_type, latitude, longitude, operator_name, road_address, base_date).
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "subway_station")
public class SubwayStation {

    @Id
    private Long id;

    /** 역사명 */
    @Column(nullable = false, length = 100)
    private String stationName;

    /** 노선명, 받은 그대로 */
    @Column(length = 100)
    private String lineName;
}

package com.realestate.transaction.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 건물 지도 정보. 마커 좌표만 엔티티에 두고, 단지 경계(boundary)는 크기가 커서 필요할 때 저장소 쿼리로 따로 읽는다.
 * 건물 1개에 0~1개이며, 좌표를 찾지 못한 건물은 행이 없다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "building_map")
public class BuildingMap {

    /** 건물 ID (PK 이면서 FK) */
    @Id
    private Long buildingId;

    /** 마커 위도 (WGS84) */
    @Column(nullable = false, precision = 9, scale = 6)
    private BigDecimal latitude;

    /** 마커 경도 (WGS84) */
    @Column(nullable = false, precision = 9, scale = 6)
    private BigDecimal longitude;

    /** 좌표 출처. VWORLD_PARCEL(지번 지오코딩), VWORLD_ROAD(도로명 지오코딩) */
    @Column(nullable = false, length = 20)
    private String source;

    /** 좌표를 마지막으로 넣은 시각 */
    @Column(nullable = false)
    private OffsetDateTime updatedAt;
}

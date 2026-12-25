package com.realestate.transaction.dto;

import com.realestate.transaction.repository.SubwayStationRepository.NearStationRow;
import java.util.List;

/**
 * 건물 주변 정보. 지금은 지하철역만 있다.
 * subwayStations 는 건물에서 직선거리로 가까운 역을 가까운 순으로 담는다. 가까운 역이 없거나 건물에 좌표가 없으면 빈 목록이다.
 */
public record NearbyResponse(List<SubwayStation> subwayStations) {

    /**
     * 역 하나의 노선 하나. 환승역은 노선마다 한 줄씩 있다. name 과 lineName 은 받은 그대로라
     * 같은 역이 노선에 따라 "도곡", "도곡역"처럼 다르게 적혀 있기도 하다. lineName 은 비어 있으면 null.
     * distanceMeters 는 건물 좌표에서 그 노선 역까지의 직선거리(미터)다. 걷는 길의 거리가 아니다.
     */
    public record SubwayStation(String name, String lineName, int distanceMeters) {
    }

    public static NearbyResponse of(List<NearStationRow> rows) {
        return new NearbyResponse(rows.stream()
                .map(row -> new SubwayStation(row.getStationName(), row.getLineName(), row.getDistanceMeters()))
                .toList());
    }
}

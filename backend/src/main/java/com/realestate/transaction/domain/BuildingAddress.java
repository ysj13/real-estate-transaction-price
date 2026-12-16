package com.realestate.transaction.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 건물을 찾는 주소. 외부 데이터(실거래가, 건축물대장)를 받았을 때 어느 건물인지 이 값으로 찾는다.
 * 건물 하나에 여러 개가 붙을 수 있다 (도로명주소 여러 개, 필지 여러 개, 옛 지번과 새 지번).
 * roadKey 와 pnu 는 고유하지 않다. 한 도로명주소나 한 필지를 건물 둘이 함께 쓰는 경우가 있다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "building_address")
public class BuildingAddress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 이 주소가 가리키는 건물 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "building_id", nullable = false)
    private Building building;

    /**
     * 도로명 키. 도로명코드 12자리-지하 여부-건물 본번-건물 부번. 예: 116804166843-0-15-0
     * 실거래가는 roadNmSggCd+roadNmCd, roadNmbCd, roadNmBonbun, roadNmBubun 으로,
     * 건축물대장은 naRoadCd, naUgrndCd, naMainBun, naSubBun 으로 만든다.
     */
    @Column(length = 30)
    private String roadKey;

    /** 도로명 (사람이 읽는 용도) */
    @Column(length = 100)
    private String roadName;

    /** 필지 번호 19자리. 시군구 5 + 법정동 5 + 필지 구분 1 + 본번 4 + 부번 4 */
    @Column(length = 19)
    private String pnu;

    /** 대표 주소 여부 */
    @Column(name = "is_main", nullable = false)
    private boolean main;
}

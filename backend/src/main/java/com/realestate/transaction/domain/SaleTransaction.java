package com.realestate.transaction.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 매매 실거래 1건. 건물의 거래 목록을 읽는 데만 쓰므로 화면에 나가는 칸만 적는다.
 * 넣는 일은 수집 쪽이 SQL 로 하고, 테이블에는 실거래 원본에서 온 칸이 더 있다
 * (housing_type, sigungu_code, legal_dong_name, jibun, total_floor_area, land_area, dong, build_year,
 * deal_type, canceled_date, registered_date).
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "sale_transaction")
public class SaleTransaction {

    @Id
    private Long id;

    /** 거래된 건물 (building.id). 필지 번호 + 주거 형태로 건물을 찾지 못한 거래는 비어 있다 */
    private Long buildingId;

    /** 단지명, 받은 그대로 (aptNm). 한 건물로 묶인 여러 단지의 거래를 구분한다 */
    @Column(length = 100)
    private String complexName;

    /** 계약일 (dealYear, dealMonth, dealDay) */
    @Column(nullable = false)
    private LocalDate dealDate;

    /** 거래금액, 만원 단위 (dealAmount) */
    @Column(nullable = false)
    private Integer dealAmount;

    /** 전용면적, ㎡ (excluUseAr). 단독·다가구는 없다 */
    @Column(precision = 9, scale = 4)
    private BigDecimal exclusiveArea;

    /** 층 (floor) */
    private Integer floor;

    /** 해제 여부 (cdealType) */
    @Column(name = "is_canceled", nullable = false)
    private boolean canceled;
}

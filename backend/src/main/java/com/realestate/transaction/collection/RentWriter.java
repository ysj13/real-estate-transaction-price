package com.realestate.transaction.collection;

import com.realestate.transaction.collection.TradeItemConverter.LegalDongCodeFinder;
import com.realestate.transaction.collection.TradeItemConverter.RentRow;
import java.sql.Date;
import java.sql.Types;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 전세·월세 거래를 rent_transaction 에 넣는다. 거래가 많아 JPA 대신 JdbcTemplate 묶음 저장을 쓴다. */
@Component
@RequiredArgsConstructor
class RentWriter implements TradeWriter {

    private static final int BATCH_SIZE = 500;

    private static final String INSERT = """
            insert into rent_transaction (building_id, closed_building_id, building_area_type_id, housing_type, sigungu_code,
                                          legal_dong_name, jibun, complex_name, deal_date, deposit, monthly_rent,
                                          exclusive_area, floor, build_year, contract_start_month, contract_end_month,
                                          contract_type, used_renewal_right, previous_deposit, previous_monthly_rent)
            select found.building_id, found.closed_building_id,
            """ + BuildingLink.AREA_TYPE_ID + """
            ,
                   ?, ?, ?, ?, ?, ?, ?, ?, raw.exclusive_area, ?, ?, ?, ?, ?, ?, ?, ?
            """ + BuildingLink.FROM_FOUND;

    private final JdbcTemplate jdbcTemplate;

    @Override
    public TradeKind kind() {
        return TradeKind.RENT;
    }

    @Override
    public void insert(String housingType, String sigunguCode, List<TradeItem> items,
                       LegalDongCodeFinder legalDongCodeFinder) {
        List<RentRow> rents = items.stream()
                .map(item -> TradeItemConverter.toRentRow(item, sigunguCode, legalDongCodeFinder))
                .toList();
        jdbcTemplate.batchUpdate(INSERT, rents, BATCH_SIZE, (ps, rent) -> {
            ps.setString(1, housingType);
            ps.setString(2, sigunguCode);
            ps.setString(3, rent.legalDongName());
            ps.setString(4, rent.jibun());
            ps.setString(5, rent.complexName());
            ps.setDate(6, Date.valueOf(rent.dealDate()));
            ps.setInt(7, rent.deposit());
            ps.setInt(8, rent.monthlyRent());
            ps.setObject(9, rent.floor(), Types.INTEGER);
            ps.setObject(10, rent.buildYear(), Types.INTEGER);
            ps.setDate(11, rent.contractStartMonth() == null ? null : Date.valueOf(rent.contractStartMonth()));
            ps.setDate(12, rent.contractEndMonth() == null ? null : Date.valueOf(rent.contractEndMonth()));
            ps.setString(13, rent.contractType());
            ps.setBoolean(14, rent.usedRenewalRight());
            ps.setObject(15, rent.previousDeposit(), Types.INTEGER);
            ps.setObject(16, rent.previousMonthlyRent(), Types.INTEGER);
            BuildingLink.bind(ps, 17, rent.pnu(), rent.exclusiveArea(), rent.dealDate(), housingType);
        });
    }
}

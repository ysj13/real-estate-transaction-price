package com.realestate.transaction.collection;

import com.realestate.transaction.collection.TradeItemConverter.LegalDongCodeFinder;
import com.realestate.transaction.collection.TradeItemConverter.SaleRow;
import java.sql.Date;
import java.sql.Types;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 매매 거래를 sale_transaction 에 넣는다. 거래가 많아 JPA 대신 JdbcTemplate 묶음 저장을 쓴다. */
@Component
@RequiredArgsConstructor
class SaleWriter implements TradeWriter {

    private static final int BATCH_SIZE = 500;

    private static final String INSERT = """
            insert into sale_transaction (building_id, closed_building_id, building_area_type_id, housing_type, sigungu_code,
                                          legal_dong_name, jibun, complex_name, deal_date, deal_amount, exclusive_area,
                                          dong, floor, build_year, deal_type,
                                          is_canceled, canceled_date, registered_date)
            select found.building_id, found.closed_building_id,
            """ + BuildingLink.AREA_TYPE_ID + """
            ,
                   ?, ?, ?, ?, ?, ?, ?, raw.exclusive_area, ?, ?, ?, ?, ?, ?, ?
            """ + BuildingLink.FROM_FOUND;

    private final JdbcTemplate jdbcTemplate;

    @Override
    public TradeKind kind() {
        return TradeKind.SALE;
    }

    @Override
    public void insert(String housingType, String sigunguCode, List<TradeItem> items,
                       LegalDongCodeFinder legalDongCodeFinder) {
        List<SaleRow> sales = items.stream()
                .map(item -> TradeItemConverter.toSaleRow(item, sigunguCode, legalDongCodeFinder))
                .toList();
        jdbcTemplate.batchUpdate(INSERT, sales, BATCH_SIZE, (ps, sale) -> {
            ps.setString(1, housingType);
            ps.setString(2, sigunguCode);
            ps.setString(3, sale.legalDongName());
            ps.setString(4, sale.jibun());
            ps.setString(5, sale.complexName());
            ps.setDate(6, Date.valueOf(sale.dealDate()));
            ps.setInt(7, sale.dealAmount());
            ps.setString(8, sale.dong());
            ps.setObject(9, sale.floor(), Types.INTEGER);
            ps.setObject(10, sale.buildYear(), Types.INTEGER);
            ps.setString(11, sale.dealType());
            ps.setBoolean(12, sale.canceled());
            ps.setDate(13, sale.canceledDate() == null ? null : Date.valueOf(sale.canceledDate()));
            ps.setDate(14, sale.registeredDate() == null ? null : Date.valueOf(sale.registeredDate()));
            BuildingLink.bind(ps, 15, sale.pnu(), sale.exclusiveArea(), sale.dealDate(), housingType);
        });
    }
}

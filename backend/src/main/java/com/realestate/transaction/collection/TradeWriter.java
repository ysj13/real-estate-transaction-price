package com.realestate.transaction.collection;

import com.realestate.transaction.collection.TradeItemConverter.LegalDongCodeFinder;
import java.util.List;

/**
 * 한 거래 종류의 원본 항목을 그 종류의 테이블에 넣는다. 종류마다 구현이 하나다.
 * 묶음을 잠그고 지우고 세는 일은 {@link TradeApplyService} 가 하고, 여기서는 넣기만 한다.
 */
interface TradeWriter {

    TradeKind kind();

    /**
     * 항목들을 넣는다. 건물과 평형은 {@link BuildingLink} 로 찾아 붙인다.
     *
     * @param housingType         거래의 주거 형태 (받은 API 의 것)
     * @param sigunguCode         수집할 때 요청한 시군구 코드
     * @param legalDongCodeFinder 법정동 이름으로 코드를 찾는 방법
     */
    void insert(String housingType, String sigunguCode, List<TradeItem> items, LegalDongCodeFinder legalDongCodeFinder);
}

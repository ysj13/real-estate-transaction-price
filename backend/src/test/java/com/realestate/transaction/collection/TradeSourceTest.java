package com.realestate.transaction.collection;

import static org.assertj.core.api.Assertions.assertThat;

import com.realestate.transaction.domain.HousingType;
import org.junit.jupiter.api.Test;

class TradeSourceTest {

    @Test
    void 주거_형태로_API_를_찾는다() {
        assertThat(TradeSource.of(TradeKind.SALE, HousingType.APT)).isEqualTo(TradeSource.MOLIT_APARTMENT_TRADE);
        assertThat(TradeSource.of(TradeKind.SALE, HousingType.OFFI)).isEqualTo(TradeSource.MOLIT_OFFICETEL_TRADE);
        assertThat(TradeSource.of(TradeKind.SALE, HousingType.ROW)).isEqualTo(TradeSource.MOLIT_ROW_HOUSE_TRADE);
    }

    @Test
    void 같은_주거_형태라도_거래_종류가_다르면_다른_API_다() {
        assertThat(TradeSource.of(TradeKind.RENT, HousingType.APT)).isEqualTo(TradeSource.MOLIT_APARTMENT_RENT);
        assertThat(TradeSource.of(TradeKind.RENT, HousingType.OFFI)).isEqualTo(TradeSource.MOLIT_OFFICETEL_RENT);
        assertThat(TradeSource.of(TradeKind.RENT, HousingType.ROW)).isEqualTo(TradeSource.MOLIT_ROW_HOUSE_RENT);
        assertThat(TradeSource.MOLIT_APARTMENT_RENT.kind()).isEqualTo(TradeKind.RENT);
    }

    @Test
    void 이미_저장된_아파트_원본의_이름을_그대로_쓴다() {
        assertThat(TradeSource.MOLIT_APARTMENT_TRADE.name()).isEqualTo("MOLIT_APARTMENT_TRADE");
    }
}

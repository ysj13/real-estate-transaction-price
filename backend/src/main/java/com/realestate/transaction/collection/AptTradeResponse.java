package com.realestate.transaction.collection;

import java.util.List;
import tools.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import tools.jackson.dataformat.xml.annotation.JacksonXmlProperty;

/**
 * 실거래가 API 응답 전체. XML 구조 그대로다.
 * {@code <response><header>...</header><body><items><item>...</item></items>...</body></response>}
 */
public record AptTradeResponse(Header header, Body body) {

    /** resultCode 000 이 성공. */
    public record Header(String resultCode, String resultMsg) {
    }

    /** totalCount 는 조건에 맞는 전체 건수, numOfRows 는 한 번에 요청한 건수. */
    public record Body(Items items, int numOfRows, int pageNo, int totalCount) {
    }

    /** 항목이 없으면 {@code <items/>} 로 오고 item 은 null 이다. */
    public record Items(
            @JacksonXmlElementWrapper(useWrapping = false)
            @JacksonXmlProperty(localName = "item")
            List<AptTradeItem> item
    ) {
    }

    /** 항목 목록. 없으면 빈 목록. */
    public List<AptTradeItem> itemList() {
        if (body == null || body.items() == null || body.items().item() == null) {
            return List.of();
        }
        return body.items().item();
    }
}

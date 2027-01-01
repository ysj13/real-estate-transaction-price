package com.realestate.transaction.domain;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * 주거 형태. 건물 한 줄은 필지 + 주거 형태다. 건물의 주거 형태는 건축물대장이 정하고, 거래의 주거 형태는 받은 API 가 정한다.
 * DB 의 housing_type 칸에는 이름({@link #name()})이 그대로 들어간다.
 * 단독·다가구는 다루지 않는다. 실거래의 지번이 가려져 와서 거래를 건물에 붙일 수 없다.
 */
public enum HousingType {

    /** 아파트. 대장 전유부의 호 용도가 아파트(02001)인 것 */
    APT("아파트"),

    /** 연립·다세대. 대장 전유부의 호 용도가 연립주택(02002)이나 다세대주택(02003)인 것 */
    ROW("연립·다세대"),

    /** 오피스텔. 대장 전유부의 호 용도가 오피스텔(14202)인 것 */
    OFFI("오피스텔");

    private final String koreanName;

    HousingType(String koreanName) {
        this.koreanName = koreanName;
    }

    /** 글에 적는 한글 이름 (아파트, 연립·다세대, 오피스텔). */
    public String koreanName() {
        return koreanName;
    }

    /** 여러 주거 형태의 이름들. 조회 조건(housing_type in ...)에 넘긴다. */
    public static Set<String> names(Set<HousingType> housingTypes) {
        return housingTypes.stream().map(HousingType::name).collect(Collectors.toSet());
    }
}

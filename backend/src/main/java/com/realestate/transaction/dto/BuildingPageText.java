package com.realestate.transaction.dto;

import com.realestate.transaction.domain.Building;
import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.domain.RentTransaction;
import com.realestate.transaction.domain.SaleTransaction;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.web.util.HtmlUtils;

/**
 * 건물 화면(/buildings/번호)의 제목과 설명. 검색 결과, 공유 미리보기, 브라우저 탭에 나온다.
 * title 은 '이름 실거래가 · 시군구 동 | 실거래뷰' 이다. 이름이 없는 건물은 '법정동 이름 + 지번'을 이름 자리에 쓴다 (화면의 buildingLabel 과 같다).
 * 가격은 제목에 넣지 않는다. 검색 엔진이 읽어 간 글을 오래 보여 주어 옛 가격이 제목에 남기 때문이다.
 * description 은 '주소와 주거 형태. 세대수, 준공 연도. 최근 거래 한 건. 맺음말' 이고 값이 없는 부분은 뺀다.
 * 최근 거래는 해제되지 않은 매매 가운데 가장 최근 것이고, 매매가 없으면 가장 최근 전세·월세다.
 * canonicalUrl 은 이 건물의 대표 주소다. 평형 표시(?area=)는 붙이지 않는다.
 */
public record BuildingPageText(String title, String description, String canonicalUrl) {

    private static final String SITE_NAME = "실거래뷰";

    /** 없는 건물의 주소로 왔을 때 head 에 넣는 줄들. 검색 엔진에 이 주소를 검색 결과에 올리지 말라고 알린다 */
    public static final String MISSING_BUILDING_HEAD_HTML = """
            <title>%s</title>
            <meta name="robots" content="noindex" />
            """.formatted(SITE_NAME);
    private static final DateTimeFormatter DEAL_DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd");

    /**
     * @param regionName 시도와 시군구 이름 (예: 서울특별시 강남구). 모르면 null
     * @param latestSale 해제되지 않은 가장 최근 매매. 없으면 null
     * @param latestRent 가장 최근 전세·월세. 없으면 null
     * @param siteOrigin 사이트 주소 (예: https://silgeoraeview.com)
     */
    public static BuildingPageText of(Building building, String regionName, SaleTransaction latestSale,
                                      RentTransaction latestRent, String siteOrigin) {
        String address = join(" ", regionName, building.getLegalDongName(), building.getJibun(),
                HousingType.valueOf(building.getHousingType()).koreanName());
        String size = join(", ",
                building.getHouseholdCount() == null ? null : "%,d세대".formatted(building.getHouseholdCount()),
                building.getApprovedDate() == null ? null : building.getApprovedDate().getYear() + "년 준공");
        String latestTrade = latestSale != null ? saleSentence(latestSale) : latestRent != null ? rentSentence(latestRent) : null;
        String closing = latestTrade == null ? "아직 신고된 실거래가 없습니다." : "매매·전세·월세 실거래가를 지도에서 확인하세요.";

        String description = Stream.of(address, size, latestTrade)
                .filter(Objects::nonNull)
                .map(sentence -> sentence + ". ")
                .collect(Collectors.joining()) + closing;
        return new BuildingPageText(titleOf(building, regionName), description, siteOrigin + "/buildings/" + building.getId());
    }

    /** 건물 화면의 제목. 지역 이름을 모르면 법정동 이름만 적는다. */
    public static String titleOf(Building building, String regionName) {
        String name = building.getDisplayName() != null ? building.getDisplayName()
                : join(" ", building.getLegalDongName(), building.getJibun());
        return "%s 실거래가 · %s | %s".formatted(name, join(" ", sigunguName(regionName), building.getLegalDongName()), SITE_NAME);
    }

    /** HTML 의 head 에 넣는 줄들. 제목, 설명, 대표 주소와 공유 미리보기용 글이다. 값은 HTML 에 넣어도 되게 바꿔 적는다. */
    public String toHeadHtml() {
        String escapedTitle = escape(title);
        String escapedDescription = escape(description);
        String escapedUrl = escape(canonicalUrl);
        return """
                <title>%s</title>
                <meta name="description" content="%s" />
                <link rel="canonical" href="%s" />
                <meta property="og:url" content="%s" />
                <meta property="og:title" content="%s" />
                <meta property="og:description" content="%s" />
                """.formatted(escapedTitle, escapedDescription, escapedUrl, escapedUrl, escapedTitle, escapedDescription);
    }

    /** HTML 에 넣어도 되게 꺾쇠·따옴표·&amp; 만 바꿔 적는다. 인코딩을 주지 않으면 가운뎃점(·) 같은 글자까지 &amp;middot; 꼴로 바뀐다. */
    private static String escape(String text) {
        return HtmlUtils.htmlEscape(text, "UTF-8");
    }

    /** 시도를 뺀 시군구 이름 (서울특별시 강남구 → 강남구, 경기도 수원시 장안구 → 수원시 장안구). */
    private static String sigunguName(String regionName) {
        if (regionName == null) {
            return null;
        }
        int space = regionName.indexOf(' ');
        return space < 0 ? regionName : regionName.substring(space + 1);
    }

    private static String saleSentence(SaleTransaction sale) {
        return "최근 매매 %s %s%s".formatted(date(sale.getDealDate()), amount(sale.getDealAmount()),
                detail(area(sale.getExclusiveArea()), sale.getFloor() == null ? null : sale.getFloor() + "층"));
    }

    private static String rentSentence(RentTransaction rent) {
        String price = rent.getMonthlyRent() > 0
                ? "최근 월세 %s 보증금 %s·월 %s".formatted(date(rent.getDealDate()), amount(rent.getDeposit()), amount(rent.getMonthlyRent()))
                : "최근 전세 %s %s".formatted(date(rent.getDealDate()), amount(rent.getDeposit()));
        return price + detail(area(rent.getExclusiveArea()));
    }

    private static String date(LocalDate date) {
        return date.format(DEAL_DATE);
    }

    /** 만원 단위 금액을 글로 적는다 (332000 → 33억 2,000만원, 110000 → 11억원, 35 → 35만원). */
    private static String amount(int tenThousandWon) {
        int hundredMillions = tenThousandWon / 10000;
        int rest = tenThousandWon % 10000;
        if (hundredMillions == 0) {
            return rest == 0 ? "0원" : "%,d만원".formatted(rest);
        }
        return rest == 0 ? hundredMillions + "억원" : "%d억 %,d만원".formatted(hundredMillions, rest);
    }

    /** 전용면적을 ㎡ 정수로 반올림해 적는다. 면적이 없으면 null. */
    private static String area(BigDecimal exclusiveArea) {
        return exclusiveArea == null ? null : "전용 " + exclusiveArea.setScale(0, RoundingMode.HALF_UP) + "㎡";
    }

    /** 괄호 안에 적는 덧붙임. 적을 것이 없으면 빈 글. */
    private static String detail(String... parts) {
        String joined = join(", ", parts);
        return joined == null ? "" : "(" + joined + ")";
    }

    /** null 을 빼고 잇는다. 남는 것이 없으면 null. */
    private static String join(String delimiter, String... parts) {
        String joined = Stream.of(parts).filter(Objects::nonNull).collect(Collectors.joining(delimiter));
        return joined.isEmpty() ? null : joined;
    }
}

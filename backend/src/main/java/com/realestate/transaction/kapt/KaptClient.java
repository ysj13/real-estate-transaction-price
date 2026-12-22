package com.realestate.transaction.kapt;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 공공데이터포털의 K-apt(공동주택관리정보시스템) API 를 호출한다. 저장은 하지 않는다.
 * <ul>
 *   <li>단지 목록: AptListService4/getSigunguAptList4 — 시군구 하나의 단지 코드와 이름</li>
 *   <li>기본정보: AptBasisInfoServiceV6/getAphusBassInfoV6 — 주소, 세대수, 동수, 사용승인일</li>
 *   <li>상세정보: AptBasisInfoServiceV6/getAphusDtlInfoV6 — 주차대수</li>
 * </ul>
 * 이 API 는 정상 요청에도 자주 HTTP_ERROR(04)를 돌려준다 (2026-12-22 확인: 0.3초 간격 30번 중 17번).
 * 그래서 부르는 쪽에서 다시 시도해야 한다.
 */
@Component
public class KaptClient {

    private static final String LIST_ENDPOINT = "https://apis.data.go.kr/1613000/AptListService4/getSigunguAptList4";
    private static final String BASIS_ENDPOINT = "https://apis.data.go.kr/1613000/AptBasisInfoServiceV6/getAphusBassInfoV6";
    private static final String DETAIL_ENDPOINT = "https://apis.data.go.kr/1613000/AptBasisInfoServiceV6/getAphusDtlInfoV6";
    static final int NUM_OF_ROWS = 1000;
    /** 하루 호출 한도를 넘었을 때의 오류 코드 */
    private static final String LIMIT_EXCEEDED_CODE = "22";

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern REASON_CODE = Pattern.compile("<returnReasonCode>(\\d+)</returnReasonCode>");
    private static final Pattern JIBUN = Pattern.compile("^(산)?\\d+(-\\d*)?$");
    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;

    /**
     * 요청마다 연결을 새로 맺는다. 연결을 다시 쓰면 오류를 내는 서버에 계속 붙어, 다시 불러도 같은 오류가 난다
     * (2026-12-22 확인: 연결을 다시 쓸 때는 시군구 8곳이 6번씩 내리 실패, 새로 맺으면 같은 요청이 절반쯤 통과).
     */
    private final RestClient restClient = RestClient.builder()
            .requestFactory(requestFactory())
            .defaultHeader(HttpHeaders.CONNECTION, "close")
            .build();
    private final String serviceKey;

    public KaptClient(@Value("${molit.service-key}") String serviceKey) {
        this.serviceKey = serviceKey;
    }

    /** 응답이 오지 않고 멈춰 있는 일이 있어(2026-12-22 에 5분 넘게 멈춤) 시간 제한을 둔다. */
    private static SimpleClientHttpRequestFactory requestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));
        return factory;
    }

    /** 목록의 단지 하나. */
    public record ListItem(String kaptCode, String name, String legalDongCode) {
    }

    /**
     * 기본정보에서 쓰는 값. 없는 항목은 null.
     *
     * @param jibun          address 에서 뽑은 지번
     * @param householdCount 세대수 (kaptdaCnt)
     * @param hoCount        호수 (hoCnt)
     * @param raw            응답 원본
     */
    public record Basis(String address, String jibun, String roadAddress, Integer householdCount, Integer hoCount,
                        Integer dongCount, LocalDate approvedDate, String raw) {
    }

    /**
     * 상세정보에서 쓰는 값.
     *
     * @param parkingCount 지상 + 지하 주차대수. 둘 다 없으면 null
     * @param raw          응답 원본
     */
    public record Detail(Integer parkingCount, String raw) {
    }

    /**
     * 시군구 하나의 단지를 모두 받는다.
     *
     * @param sigunguCode 법정동 시군구 코드 5자리
     * @throws KaptLimitExceededException 하루 호출 한도를 넘었을 때
     * @throws KaptApiException 그 밖의 오류
     */
    public List<ListItem> fetchSigunguList(String sigunguCode) {
        List<ListItem> all = new ArrayList<>();
        int pageNo = 1;
        while (true) {
            JsonNode body = bodyOf(call(LIST_ENDPOINT, "&sigunguCode=" + sigunguCode + "&pageNo=" + pageNo
                    + "&numOfRows=" + NUM_OF_ROWS, "시군구 " + sigunguCode));
            List<ListItem> page = parseList(body);
            all.addAll(page);
            int total = body.path("totalCount").asInt(0);
            if (all.size() >= total || page.isEmpty()) {
                if (all.size() != total) {
                    throw new KaptApiException("전체 " + total + "건 중 " + all.size() + "건만 받았습니다 (시군구 " + sigunguCode + ")");
                }
                return all;
            }
            pageNo++;
        }
    }

    /** @return 단지의 기본정보. K-apt 에 없는 코드면 비어 있다 */
    public Optional<Basis> fetchBasis(String kaptCode) {
        return parseBasis(bodyOf(call(BASIS_ENDPOINT, "&kaptCode=" + kaptCode, "단지 " + kaptCode)));
    }

    /** @return 단지의 상세정보. K-apt 에 없는 코드면 비어 있다 */
    public Optional<Detail> fetchDetail(String kaptCode) {
        return parseDetail(bodyOf(call(DETAIL_ENDPOINT, "&kaptCode=" + kaptCode, "단지 " + kaptCode)));
    }

    /**
     * .env 의 인증키는 이미 URL 인코딩된 값이라, 주소를 만드는 도구에 맡기지 않고 완성된 문자열로 URI 를 만든다.
     */
    private String call(String endpoint, String query, String what) {
        if (serviceKey == null || serviceKey.isBlank()) {
            throw new KaptApiException("MOLIT_SERVICE_KEY 가 설정되지 않았습니다");
        }
        URI uri = URI.create(endpoint + "?serviceKey=" + serviceKey + query + "&_type=json");
        try {
            return restClient.get().uri(uri)
                    .exchange((request, response) -> new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
        } catch (RestClientException e) {
            // 예외 메시지에 주소(인증키 포함)가 들어갈 수 있어 원인 예외를 붙이지 않는다.
            throw new KaptApiException("호출에 실패했습니다 (" + what + "): " + e.getClass().getSimpleName());
        }
    }

    /**
     * 응답에서 body 를 꺼낸다. 오류 응답이면 예외를 던진다. 호출 없이 테스트할 수 있게 따로 둔다.
     * 오류는 JSON(OpenAPI_ServiceResponse)으로도, XML 로도 온다.
     */
    static JsonNode bodyOf(String text) {
        String trimmed = text == null ? "" : text.strip();
        if (trimmed.startsWith("<")) {
            Matcher matcher = REASON_CODE.matcher(trimmed);
            throw errorOf(matcher.find() ? matcher.group(1) : "", "XML 오류 응답");
        }
        JsonNode root;
        try {
            root = JSON.readTree(trimmed);
        } catch (JacksonException e) {
            throw new KaptApiException("K-apt 응답을 읽지 못했습니다");
        }
        JsonNode error = root.path("OpenAPI_ServiceResponse").path("cmmMsgHeader");
        if (error.isObject()) {
            throw errorOf(error.path("returnReasonCode").asString(""), error.path("returnAuthMsg").asString(""));
        }
        JsonNode response = root.path("response");
        String resultCode = response.path("header").path("resultCode").asString("");
        if (!"00".equals(resultCode)) {
            throw errorOf(resultCode, response.path("header").path("resultMsg").asString(""));
        }
        return response.path("body");
    }

    private static KaptApiException errorOf(String code, String message) {
        if (LIMIT_EXCEEDED_CODE.equals(code)) {
            return new KaptLimitExceededException(message);
        }
        return new KaptApiException("K-apt 오류 " + code + ": " + message);
    }

    static List<ListItem> parseList(JsonNode body) {
        List<ListItem> items = new ArrayList<>();
        for (JsonNode item : body.path("items")) {
            String code = text(item, "kaptCode");
            String name = text(item, "kaptName");
            String dong = text(item, "bjdCode");
            if (code != null && name != null && dong != null) {
                items.add(new ListItem(code, name, dong));
            }
        }
        return items;
    }

    static Optional<Basis> parseBasis(JsonNode body) {
        JsonNode item = body.path("item");
        if (text(item, "kaptCode") == null) {
            return Optional.empty();
        }
        String address = text(item, "kaptAddr");
        return Optional.of(new Basis(address, jibunOf(address), text(item, "doroJuso"), number(item, "kaptdaCnt"),
                number(item, "hoCnt"), number(item, "kaptDongCnt"), date(item, "kaptUsedate"), item.toString()));
    }

    static Optional<Detail> parseDetail(JsonNode body) {
        JsonNode item = body.path("item");
        if (text(item, "kaptCode") == null) {
            return Optional.empty();
        }
        Integer ground = number(item, "kaptdPcnt");
        Integer underground = number(item, "kaptdPcntu");
        Integer parking = ground == null && underground == null
                ? null : (ground == null ? 0 : ground) + (underground == null ? 0 : underground);
        return Optional.of(new Detail(parking, item.toString()));
    }

    /**
     * 지번 주소에서 지번을 뽑는다. 주소는 "서울특별시 강남구 개포동 660-4 단지명" 꼴이고, 부번 없이 "1279-" 로 끝나기도 한다.
     *
     * @return 지번. 예: 660-4, 1279, 산12-3. 찾지 못하면 null
     */
    static String jibunOf(String address) {
        if (address == null) {
            return null;
        }
        String[] tokens = address.strip().split("\\s+");
        // 맨 앞(시도)은 지번일 수 없다. 단지명이 숫자로 시작해도 지번이 먼저 나온다.
        for (int i = 1; i < tokens.length; i++) {
            if (JIBUN.matcher(tokens[i]).matches()) {
                String jibun = tokens[i].endsWith("-") ? tokens[i].substring(0, tokens[i].length() - 1) : tokens[i];
                return jibun.endsWith("-0") ? jibun.substring(0, jibun.length() - 2) : jibun;
            }
        }
        return null;
    }

    private static String text(JsonNode item, String field) {
        JsonNode node = item.path(field);
        if (node.isMissingNode() || node.isNull() || node.isContainer()) {
            return null;
        }
        String value = node.asString("").strip();
        return value.isEmpty() ? null : value;
    }

    /** 숫자는 6702.0 같은 수로도, "74" 같은 문자열로도 온다. */
    private static Integer number(JsonNode item, String field) {
        String value = text(item, field);
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value.replace(",", "")).intValue();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static LocalDate date(JsonNode item, String field) {
        String value = text(item, field);
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value, DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}

package com.realestate.transaction.geocode;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 브이월드 2D데이터 API 의 연속지적도(LP_PA_CBND_BUBUN)에서 필지 하나의 경계를 받는다. 저장은 하지 않는다.
 * 응답의 status 는 OK(찾음), NOT_FOUND(못 찾음), ERROR(오류) 셋 중 하나다.
 */
@Component
public class VworldParcelClient {

    private static final String ENDPOINT = "https://api.vworld.kr/req/data";
    /** 하루 호출 한도를 넘었을 때의 오류 코드 */
    private static final String LIMIT_EXCEEDED_CODE = "OVER_REQUEST_LIMIT";
    /**
     * 이 API 는 Referer 헤더가 없으면 키가 맞아도 INCORRECT_KEY 로 거절한다 (2026-12-22 확인: 없으면 15번 중 0번, 있으면 15번 중 15번 성공).
     * 값은 무엇이든 통과했고, 지오코더 API 는 헤더 없이도 된다.
     */
    private static final String REFERER = "http://localhost";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RestClient restClient = RestClient.create();
    private final String key;

    public VworldParcelClient(@Value("${vworld.key}") String key) {
        this.key = key;
    }

    /**
     * @param pnu 필지 고유 번호 19자리
     * @return 필지 경계 GeoJSON 도형 문자열(MultiPolygon, 좌표는 경도·위도 순서, WGS84). 필지를 찾지 못하면 비어 있다
     * @throws VworldLimitExceededException 하루 호출 한도를 넘었을 때
     * @throws VworldApiException 그 밖의 오류
     */
    public Optional<String> fetchBoundary(String pnu) {
        if (key == null || key.isBlank()) {
            throw new VworldApiException("VWORLD_KEY 가 설정되지 않았습니다");
        }
        URI uri = UriComponentsBuilder.fromUriString(ENDPOINT)
                .queryParam("service", "data")
                .queryParam("request", "GetFeature")
                .queryParam("data", "LP_PA_CBND_BUBUN")
                .queryParam("format", "json")
                .queryParam("crs", "EPSG:4326")
                .queryParam("geometry", "true")
                .queryParam("attribute", "false")
                .queryParam("attrFilter", "pnu:=:" + pnu)
                .queryParam("key", key)
                .encode()
                .build()
                .toUri();
        String body;
        try {
            body = restClient.get().uri(uri)
                    .header(HttpHeaders.REFERER, REFERER)
                    .exchange((request, response) -> new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
        } catch (RestClientException e) {
            // 예외 메시지에 주소(인증키 포함)가 들어갈 수 있어 원인 예외를 붙이지 않는다.
            throw new VworldApiException("호출에 실패했습니다 (PNU " + pnu + "): " + e.getClass().getSimpleName());
        }
        return parse(body);
    }

    /** 응답 JSON 을 읽는다. 호출 없이 테스트할 수 있게 따로 둔다. 필지가 여러 개 오면 첫 번째를 쓴다. */
    static Optional<String> parse(String json) {
        JsonNode response;
        try {
            response = JSON.readTree(json).path("response");
        } catch (JacksonException e) {
            throw new VworldApiException("브이월드 응답을 읽지 못했습니다");
        }
        String status = response.path("status").asString("");
        switch (status) {
            case "OK" -> {
                JsonNode geometry = response.path("result").path("featureCollection").path("features").path(0).path("geometry");
                if (!geometry.isObject()) {
                    return Optional.empty();
                }
                return Optional.of(geometry.toString());
            }
            case "NOT_FOUND" -> {
                return Optional.empty();
            }
            default -> {
                String code = response.path("error").path("code").asString("");
                String text = response.path("error").path("text").asString("");
                if (LIMIT_EXCEEDED_CODE.equals(code)) {
                    throw new VworldLimitExceededException(text);
                }
                throw new VworldApiException("브이월드 오류 " + status + " " + code + ": " + text);
            }
        }
    }
}

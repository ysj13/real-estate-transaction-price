package com.realestate.transaction.geocode;

import java.math.BigDecimal;
import java.net.URI;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 브이월드 지오코더 API 로 주소를 좌표(WGS84)로 바꾼다. 저장은 하지 않는다.
 * 응답의 status 는 OK(찾음), NOT_FOUND(못 찾음), ERROR(오류) 셋 중 하나다.
 */
@Component
public class VworldGeocodeClient {

    private static final String ENDPOINT = "https://api.vworld.kr/req/address";
    /** 하루 호출 한도를 넘었을 때의 오류 코드 */
    private static final String LIMIT_EXCEEDED_CODE = "OVER_REQUEST_LIMIT";

    /** 주소 종류. 지번 주소와 도로명 주소를 따로 요청해야 한다. */
    public enum AddressType { PARCEL, ROAD }

    /** 좌표. latitude 위도, longitude 경도. */
    public record Point(BigDecimal latitude, BigDecimal longitude) {
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RestClient restClient = RestClient.create();
    private final String key;

    public VworldGeocodeClient(@Value("${vworld.key}") String key) {
        this.key = key;
    }

    /**
     * @param address 시도부터 적은 주소. 예: 서울특별시 강남구 청담동 35-47
     * @return 좌표. 주소를 찾지 못하면 비어 있다
     * @throws VworldLimitExceededException 하루 호출 한도를 넘었을 때
     * @throws VworldApiException 그 밖의 오류
     */
    public Optional<Point> geocode(String address, AddressType type) {
        if (key == null || key.isBlank()) {
            throw new VworldApiException("VWORLD_KEY 가 설정되지 않았습니다");
        }
        // 한글 주소가 들어가므로 주소를 만드는 도구에 인코딩을 맡긴다 (이 키는 인코딩되지 않은 값이다).
        URI uri = UriComponentsBuilder.fromUriString(ENDPOINT)
                .queryParam("service", "address")
                .queryParam("request", "getcoord")
                .queryParam("version", "2.0")
                .queryParam("crs", "epsg:4326")
                .queryParam("address", address)
                .queryParam("refine", "true")
                .queryParam("simple", "false")
                .queryParam("format", "json")
                .queryParam("type", type.name())
                .queryParam("key", key)
                .encode()
                .build()
                .toUri();
        String body;
        try {
            body = restClient.get().uri(uri)
                    .exchange((request, response) -> new String(response.getBody().readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8));
        } catch (RestClientException e) {
            // 예외 메시지에 주소(인증키 포함)가 들어갈 수 있어 원인 예외를 붙이지 않는다.
            throw new VworldApiException("호출에 실패했습니다 (" + address + "): " + e.getClass().getSimpleName());
        }
        return parse(body);
    }

    /** 응답 JSON 을 읽는다. 호출 없이 테스트할 수 있게 따로 둔다. */
    static Optional<Point> parse(String json) {
        JsonNode response;
        try {
            response = JSON.readTree(json).path("response");
        } catch (JacksonException e) {
            throw new VworldApiException("브이월드 응답을 읽지 못했습니다");
        }
        String status = response.path("status").asString("");
        switch (status) {
            case "OK" -> {
                JsonNode point = response.path("result").path("point");
                // x 가 경도, y 가 위도다.
                return Optional.of(new Point(
                        new BigDecimal(point.path("y").asString()),
                        new BigDecimal(point.path("x").asString())));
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

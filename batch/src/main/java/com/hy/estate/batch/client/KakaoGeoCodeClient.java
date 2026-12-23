package com.hy.estate.batch.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 카카오 로컬 API의 주소 검색을 호출하는 클라이언트. 주소 문자열 → KakaoAddressResponse.
 * 지오코딩 = 주소를 좌표(경도, 위도)로 바꾸는 것. 정부 실거래 API에 좌표가 없어서 필요하다.
 *
 *   GET https://dapi.kakao.com/v2/local/search/address.json?query=서울특별시 강남구 대치동 316
 *   Authorization: KakaoAK {REST API 키}
 *
 * 1-5의 AptTradeApiClient와 다른 점
 *   | 항목   | 공공데이터(AptTradeApiClient)         | 카카오(이 클래스)                                   |
 *   | 키     | URL 쿼리 ?serviceKey=                 | 헤더 Authorization → URL·예외 메시지에 키가 찍히지 않음 |
 *   | 인코딩 | 키가 이미 인코딩돼 build(true)로 막음  | 검색어에 한글·공백이 있어 인코딩이 필요 → uriBuilder 람다가 처리 |
 *   | 응답   | 원본 저장이 필요해 String으로 받음     | 원본 저장이 필요 없어 record로 바로 받음              |
 *
 * - 결정 34: 제공자는 카카오. 결제 수단을 연결하지 않아 무료 쿼터를 넘으면 과금 대신 429로 막힌다.
 * - 키는 환경변수 KAKAO_REST_API_KEY → application.yml kakao.rest-api-key로 들어온다(코드·커밋에 없음).
 */
@Component
public class KakaoGeoCodeClient {

    // baseUrl이 이미 들어간 RestClient. 아래 searchAddress()에서는 경로만 붙인다.
    private final RestClient restClient;
    private final String baseUrl;
    private final String restApiKey;

    /**
     * - RestClient.Builder: Boot가 주입할 때마다 새 빌더를 만들어 준다(prototype 스코프).
     *   그래서 여기서 baseUrl(...)로 빌더를 바꿔도 AptTradeApiClient가 받은 빌더에는 영향이 없다.
     * - builder.baseUrl(baseUrl): 이후 모든 요청이 https://dapi.kakao.com을 기준으로 붙는다.
     *   주의: path(baseUrl + "/v2/...")처럼 경로에 주소를 넣으면 path()가 //를 /로 합쳐
     *   "https:/dapi.kakao.com"이 되어 호출이 실패한다(직접 확인함).
     */
    public KakaoGeoCodeClient(RestClient.Builder builder,
                              @Value("${kakao.base-url}") String baseUrl,
                              @Value("${kakao.rest-api-key}") String restApiKey) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.baseUrl = baseUrl;
        this.restApiKey = restApiKey;
    }

    /**
     * 주소 하나를 검색한다.
     *
     * @param query 검색할 전체 주소. 예) "서울특별시 강남구 대치동 316"
     * @return 응답 record. 못 찾으면 documents가 빈 List다(예외가 아님).
     *         HTTP 4xx/5xx(잘못된 키 401, 쿼터 초과 429 등)나 네트워크 오류는 예외로 던진다 → GeocodeService가 FAILED로 처리.
     *
     * - uri(uriBuilder -> ...): 람다 안에서 경로와 쿼리를 조립하면 스프링이 한글·공백을 %EC%84%9C...처럼 인코딩한다.
     * - header("Authorization", "KakaoAK " + 키): 카카오 REST API 인증 형식. "KakaoAK " 뒤에 공백 하나가 있다.
     * - analyze_type 파라미터는 넣지 않았다 → 기본값 similar(비슷한 주소도 결과로 줌). 결정 54에서 측정 후 확정.
     */
    public KakaoAddressResponse searchAddress(String query) {
        return restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/v2/local/search/address.json")
                        .queryParam("query",query)
                        .build())
                .header("Authorization", "KakaoAK " + restApiKey)
                .retrieve()
                .body(KakaoAddressResponse.class);
    }


}

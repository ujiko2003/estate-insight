package com.hy.estate.batch.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class KakaoGeoCodeClient {

    private final RestClient restClient;
    private final String baseUrl;
    private final String restApiKey;

    public KakaoGeoCodeClient(RestClient.Builder builder,
                              @Value("${kakao.base-url}") String baseUrl,
                              @Value("${kakao.rest-api-key}") String restApiKey) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.baseUrl = baseUrl;
        this.restApiKey = restApiKey;
    }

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

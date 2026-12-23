package com.hy.estate.batch.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

/**
 * 국토교통부 아파트 매매 실거래가 API를 호출하는 클라이언트. XML 응답을 문자열 그대로 돌려준다.
 *
 * - 파싱은 하지 않는다(AptTradeXmlParser 담당). 원본을 파싱 전에 파일로 저장해야 해서 문자열로 받는다.
 * - RestClient: Spring 6.1부터 있는 동기 HTTP 클라이언트. RestTemplate의 후속이고 메서드 체인 방식이다.
 * - 주소와 키는 application.yml의 public-data.apt-trade.*에서 주입받는다.
 *   service-key는 환경변수 PUBLIC_DATA_SERVICE_KEY에서 오며, 코드나 커밋에 넣지 않는다.
 */
@Component
public class AptTradeApiClient {

    private final RestClient restClient;
    private final String baseUrl;
    private final String serviceKey;

    /**
     * - RestClient.Builder: Boot가 기본 설정(메시지 변환기 등)을 해 둔 빌더를 주입한다. build()로 RestClient를 만든다.
     * - @Value("${...}"): application.yml 값을 문자열로 주입한다.
     */
    public AptTradeApiClient(RestClient.Builder builder,
                             @Value("${public-data.apt-trade.base-url}") String baseUrl,
                             @Value("${public-data.apt-trade.service-key}") String serviceKey) {
        this.restClient = builder.build();
        this.baseUrl = baseUrl;
        this.serviceKey = serviceKey;
    }

    /**
     * 한 페이지를 요청한다.
     * 예) GET {baseUrl}/getRTMSDataSvcAptTradeDev?serviceKey=...&LAWD_CD=11680&DEAL_YMD=202610&pageNo=1&numOfRows=1000
     *
     * @param lawdCd   시군구 코드 5자리 (= region.sgg_code)
     * @param dealYmd  계약년월 YYYYMM
     * @param pageNo   1부터 시작하는 페이지 번호
     * @param pageSize 페이지당 건수
     * @return 응답 XML 문자열
     *
     * - build(true): "값이 이미 인코딩돼 있다"는 뜻. 공공데이터 서비스키는 %2B처럼 인코딩된 형태로 발급되므로,
     *   다시 인코딩하면(%252B) 인증이 실패한다.
     * - retrieve().body(String.class): 응답 본문을 String으로 받는다. 4xx/5xx면 예외를 던진다.
     *   그래서 429 같은 오류 응답 본문은 원본으로 저장되지 않는다(OPEN_QUESTIONS).
     */
    public String fetchPage(String lawdCd, String dealYmd, int pageNo, int pageSize){
        URI uri = UriComponentsBuilder.fromUriString(baseUrl)
                .path("/getRTMSDataSvcAptTradeDev")
                .queryParam("serviceKey",serviceKey)
                .queryParam("LAWD_CD",lawdCd)
                .queryParam("DEAL_YMD",dealYmd)
                .queryParam("pageNo",pageNo)
                .queryParam("numOfRows",pageSize)
                .build(true)
                .toUri();

        return restClient.get()
                .uri(uri)
                .retrieve()
                .body(String.class);
    }

}

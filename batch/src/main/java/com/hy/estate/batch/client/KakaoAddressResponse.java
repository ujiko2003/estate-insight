package com.hy.estate.batch.client;

import java.util.List;

/**
 * 카카오 주소 검색 API 응답 JSON과 "같은 모양"으로 만든 record. 필요한 필드만 담는다.
 *
 *   {                                         → KakaoAddressResponse
 *     "documents": [                          →   documents (List<Document>), 못 찾으면 빈 배열 []
 *       { "x": "127.0654...",                 →     Document.x  경도(lng), 문자열
 *         "y": "37.4975...",                  →     Document.y  위도(lat), 문자열
 *         "address": {...}, "road_address": {...}, ... }   ← record에 없는 필드는 Jackson이 무시
 *     ],
 *     "meta": { "total_count": 1, ... }       ← 쓰지 않아서 record에 없음
 *   }
 *
 * - 1-5의 AptTradeResponse(XML)와 같은 원리: JSON 키 이름 = record 필드 이름으로 짝지어진다.
 *   JSON은 배열([ ])이 있어서 XML처럼 @JacksonXmlElementWrapper 같은 애너테이션이 필요 없다.
 * - KakaoGeoCodeClient의 .body(KakaoAddressResponse.class)가 이 record로 바로 변환한다.
 * - 실제 응답 샘플: src/test/resources/kakao/address-found.json, address-not-found.json
 */
public record KakaoAddressResponse(List<Document> documents) {

    /**
     * 검색 결과 1건.
     * - x = 경도(longitude, 동서), y = 위도(latitude, 남북). 수학 좌표(x, y)와 같은 순서라 "경도가 먼저"다.
     *   우리가 말로 할 때의 "위도, 경도" 순서와 반대라 뒤바꾸기 쉽다.
     * - 최상위 x, y를 쓴다. road_address 안에도 x, y가 있지만 도로명 출입구 위치라 값이 조금 다르다
     *   (은마: 지번 127.06544 / 도로명 127.06591).
     * - 문자열로 받는 이유: 카카오가 문자열로 준다. 숫자 변환은 GeocodeService에서 Double.parseDouble로 직접 한다.
     */
    public record Document(String x, String y) {
    }
}

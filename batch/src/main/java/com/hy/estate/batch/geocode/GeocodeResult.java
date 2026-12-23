package com.hy.estate.batch.geocode;

/**
 * 지오코딩 결과 하나.
 *
 * @param status SUCCESS / NOT_FOUND / FAILED
 * @param lng    경도(longitude). SUCCESS일 때만 값이 있고, 나머지는 null
 * @param lat    위도(latitude). SUCCESS일 때만 값이 있고, 나머지는 null
 *
 * 예) SUCCESS(127.065443830953, 37.4975398441337) = 은마아파트(대치동 316)
 *
 * - double이 아니라 Double: 좌표가 없을 때 null을 담아야 해서. 기본형 double은 null이 안 되고 0.0이 되는데,
 *   (0.0, 0.0)은 아프리카 앞바다의 실제 좌표라 "좌표 없음"과 구별할 수 없다.
 * - 이름을 x/y가 아니라 lng/lat로 둔 이유: 순서를 이름으로 드러내 경도·위도 뒤바뀜을 막기 위해서(결정 55).
 */
public record GeocodeResult(GeocodeStatus status, Double lng, Double lat) {
}

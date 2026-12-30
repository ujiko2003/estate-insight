package com.hy.estate.batch.geocode;

/**
 * [geocodeStep - Processor가 Writer로 넘기는 것] 좌표를 찾은 단지 하나.
 *
 * 예) GeocodedComplex("11680-218", lat=37.4975398441337, lng=127.065443830953)  ← 은마
 *
 * - 좌표를 찾은 단지만 이 객체가 된다. 못 찾은 단지는 Processor가 null을 돌려줘서 Writer까지 오지 않는다.
 * - lat(위도, 37.x) / lng(경도, 127.x): 이름을 분명히 붙여 두면 ST_MakePoint(경도, 위도) 순서 실수를 줄인다.
 *   만드는 쪽(GeocodeProcessor)도 이 필드 순서(lat, lng)대로 넣는다.
 */
public record GeocodedComplex(String aptSeq, Double lat, Double lng) {
}

package com.hy.estate.batch.geocode;

/**
 * 지오코딩 결과 상태. geocode_cache.status 컬럼 값과 이름이 같다(저장: status.name(), 읽기: GeocodeStatus.valueOf("SUCCESS")).
 *
 *   SUCCESS   카카오가 좌표를 줌             → 캐시 적중(다시 호출하지 않음)
 *   NOT_FOUND 카카오가 빈 결과를 줌(없는 주소) → 캐시 적중(다시 호출하지 않음). "없음"도 캐시하는 negative caching
 *   FAILED    호출 자체가 실패(네트워크, 401, 429, 5xx) → 캐시에 남기지만 적중으로 보지 않고 다음에 재시도
 *
 * NOT_FOUND와 FAILED를 나누는 이유: NOT_FOUND는 다시 물어도 결과가 같고(한도 낭비), FAILED는 일시적이라 다시 물으면 될 수 있다.
 * (결정 53)
 */
public enum GeocodeStatus {
    SUCCESS, NOT_FOUND, FAILED
}

package com.hy.estate.batch.geocode;

import java.util.Optional;

/**
 * 지오코딩 결과 캐시. "어디에 저장하는지"를 숨기는 인터페이스다.
 *
 *   GeocodeService ──쓴다──▶ GeocodeCache
 *                               ▲ 구현
 *                    JdbcGeocodeCache        : 실제 DB(geocode_cache 테이블)
 *                    MemoryGeocodeCache      : 테스트용 Map (GeocodeServiceTest 안)
 *
 * 인터페이스로 둔 이유: 서비스의 캐시 규칙(적중·재시도)을 DB 없이 단위 테스트하기 위해서다.
 * 테스트가 실제 DB에 쓰면 실행할 때마다 데이터가 바뀐다. 1-6의 RawResponseStore와 같은 방식이다.
 *
 * 주의: GeocodeService가 이 인터페이스를 "구현"하면 안 된다. 서비스는 캐시를 "가지고 쓰는" 쪽이다.
 * 구현까지 하면 스프링이 서비스를 만들 때 자기 자신을 주입하려는 순환 참조가 생긴다.
 */
public interface GeocodeCache {

    /**
     * @param addressKey 정리된 전체 주소(앞뒤 공백 제거, 연속 공백 하나)
     * @return 캐시에 있으면 그 결과, 없으면 Optional.empty(). FAILED도 그대로 돌려주며, 적중으로 볼지는 서비스가 판단한다.
     */
    Optional<GeocodeResult> find(String addressKey);

    /**
     * 결과를 저장한다. 같은 키가 이미 있으면 덮어쓴다(FAILED → 재시도 성공 시 SUCCESS로 바뀜).
     */
    void save(String addressKey, GeocodeResult result);


}

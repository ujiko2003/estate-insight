package com.hy.estate.batch.geocode;

import com.hy.estate.batch.client.KakaoAddressResponse;
import com.hy.estate.batch.client.KakaoGeoCodeClient;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

// 실제 카카오와 DB를 쓰지 않는다. 호출을 기록하는 가짜 클라이언트와 Map 기반 캐시로 캐시 우선 규칙만 확인한다(결정 53).
class GeocodeServiceTest {

    private static final String ADDRESS = "서울특별시 강남구 대치동 316";

    /** 호출된 주소를 기록하고, 정해 둔 응답을 돌려주거나 예외를 던지는 가짜 카카오 클라이언트 */
    private static class FakeKakaoClient extends KakaoGeoCodeClient {
        private final List<String> calls = new ArrayList<>();
        private final List<Object> answers;   // KakaoAddressResponse 또는 RuntimeException, 호출 순서대로

        FakeKakaoClient(Object... answers) {
            super(RestClient.builder(), "http://unused", "unused");
            this.answers = List.of(answers);
        }

        @Override
        public KakaoAddressResponse searchAddress(String query) {
            calls.add(query);
            Object answer = answers.get(Math.min(calls.size(), answers.size()) - 1);
            if (answer instanceof RuntimeException e) {
                throw e;
            }
            return (KakaoAddressResponse) answer;
        }
    }

    /** DB 대신 Map에 저장하는 캐시 */
    private static class MemoryGeocodeCache implements GeocodeCache {
        private final Map<String, GeocodeResult> saved = new HashMap<>();

        @Override
        public Optional<GeocodeResult> find(String addressKey) {
            return Optional.ofNullable(saved.get(addressKey));
        }

        @Override
        public void save(String addressKey, GeocodeResult result) {
            saved.put(addressKey, result);
        }
    }

    private static KakaoAddressResponse found(String x, String y) {
        return new KakaoAddressResponse(List.of(new KakaoAddressResponse.Document(x, y)));
    }

    private static KakaoAddressResponse notFound() {
        return new KakaoAddressResponse(List.of());
    }

    // DoD 1: 같은 주소를 두 번 조회하면 외부 API는 한 번만 호출된다
    @Test
    void 같은_주소를_두_번_조회하면_카카오는_한_번만_호출된다() {
        FakeKakaoClient kakao = new FakeKakaoClient(found("127.065443830953", "37.4975398441337"));
        MemoryGeocodeCache cache = new MemoryGeocodeCache();
        GeocodeService service = new GeocodeService(kakao, cache);

        GeocodeResult first = service.geocode(ADDRESS);
        GeocodeResult second = service.geocode(ADDRESS);

        assertThat(kakao.calls).hasSize(1);
        assertThat(first.status()).isEqualTo(GeocodeStatus.SUCCESS);
        // x = 경도(lng), y = 위도(lat). 뒤바뀌면 여기서 실패한다
        assertThat(first.lng()).isEqualTo(127.065443830953);
        assertThat(first.lat()).isEqualTo(37.4975398441337);
        assertThat(second).isEqualTo(first);
    }

    // DoD 2: 찾지 못한 주소도 캐시에 남아, 다시 조회해도 외부 API를 부르지 않는다(negative caching)
    @Test
    void 없는_주소도_캐시되어_다시_호출하지_않는다() {
        FakeKakaoClient kakao = new FakeKakaoClient(notFound());
        MemoryGeocodeCache cache = new MemoryGeocodeCache();
        GeocodeService service = new GeocodeService(kakao, cache);

        GeocodeResult first = service.geocode(ADDRESS);
        GeocodeResult second = service.geocode(ADDRESS);

        assertThat(kakao.calls).hasSize(1);
        assertThat(first.status()).isEqualTo(GeocodeStatus.NOT_FOUND);
        assertThat(first.lng()).isNull();
        assertThat(second.status()).isEqualTo(GeocodeStatus.NOT_FOUND);
        assertThat(cache.saved.get(ADDRESS).status()).isEqualTo(GeocodeStatus.NOT_FOUND);
    }

    // 결정 53: FAILED(일시적 오류)는 캐시에 남지만 적중으로 보지 않고 다음 조회에서 다시 호출한다
    @Test
    void 호출_실패는_FAILED로_남고_다음_조회에서_재시도한다() {
        FakeKakaoClient kakao = new FakeKakaoClient(
                new IllegalStateException("429 Too Many Requests"),
                found("127.065443830953", "37.4975398441337"));
        MemoryGeocodeCache cache = new MemoryGeocodeCache();
        GeocodeService service = new GeocodeService(kakao, cache);

        GeocodeResult first = service.geocode(ADDRESS);
        assertThat(first.status()).isEqualTo(GeocodeStatus.FAILED);
        assertThat(cache.saved.get(ADDRESS).status()).isEqualTo(GeocodeStatus.FAILED);

        GeocodeResult second = service.geocode(ADDRESS);
        assertThat(kakao.calls).hasSize(2);
        assertThat(second.status()).isEqualTo(GeocodeStatus.SUCCESS);
        assertThat(cache.saved.get(ADDRESS).status()).isEqualTo(GeocodeStatus.SUCCESS);
    }

    // 결정 53: 캐시 키는 앞뒤 공백 제거 + 연속 공백 하나로. 표기만 다른 같은 주소는 같은 키로 적중한다
    @Test
    void 공백만_다른_주소는_같은_캐시_키를_쓴다() {
        FakeKakaoClient kakao = new FakeKakaoClient(found("127.065443830953", "37.4975398441337"));
        MemoryGeocodeCache cache = new MemoryGeocodeCache();
        GeocodeService service = new GeocodeService(kakao, cache);

        service.geocode(" 서울특별시  강남구 대치동   316 ");
        service.geocode(ADDRESS);

        assertThat(kakao.calls).containsExactly(ADDRESS);
        assertThat(cache.saved).containsOnlyKeys(ADDRESS);
    }
}

package com.hy.estate.batch.geocode;

import com.hy.estate.batch.client.KakaoAddressResponse;
import com.hy.estate.batch.client.KakaoGeoCodeClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * 캐시 우선(cache-aside) 지오코딩. 주소 하나 → 좌표.
 *
 *   geocode("서울특별시 강남구 대치동 316")
 *     1. 캐시 키 만들기: 앞뒤 공백 제거, 연속 공백 하나로
 *     2. 캐시 조회 ─ SUCCESS   → 저장된 좌표 반환 (카카오 호출 X)
 *                 ├ NOT_FOUND → "없음" 반환       (카카오 호출 X)
 *                 └ 없음 / FAILED → 3으로
 *     3. 카카오 호출 ─ 결과 있음   → SUCCESS(경도, 위도)
 *                   ├ 빈 결과     → NOT_FOUND
 *                   └ 예외       → FAILED (+ warn 로그)
 *     4. 결과를 캐시에 저장하고 반환
 *
 * 왜 캐시인가: 카카오에는 일일 호출 한도가 있다. 단지는 매일 다시 수집되지만 주소는 거의 바뀌지 않으므로,
 * 한 번 찾은 결과를 재사용하면 두 번째 실행부터는 새 단지만큼만 호출한다(DoD 1: 두 번째 실행 호출 0회).
 *
 * - 이 서비스는 주소 하나만 다룬다. 지번으로 못 찾으면 도로명으로 다시 묻는 것(결정 52)은 호출하는 쪽(geocodeStep)이 한다.
 * - 예외를 던지지 않고 FAILED로 돌려주는 이유: 단지 하나의 실패가 Step 전체를 멈추지 않게 하기 위해서다(1-6과 같은 원칙).
 * - @Slf4j(Lombok): private static final Logger log = LoggerFactory.getLogger(GeocodeService.class)를 대신 만들어 준다.
 * - @Service: @Component와 기능이 같고, "비즈니스 로직 담당"이라는 표시다.
 * - 단위 테스트: GeocodeServiceTest (가짜 카카오 클라이언트 + Map 캐시)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GeocodeService {

    private final KakaoGeoCodeClient kakaoGeoCodeClient;
    private final GeocodeCache geocodeCache;

    /**
     * @param address 조회할 전체 주소. 예) "서울특별시 강남구 대치동 316"
     * @return SUCCESS(좌표) / NOT_FOUND / FAILED. 예외를 던지지 않는다.
     */
    public GeocodeResult geocode(String address) {
        // 캐시 키 정리. 정규식 \s+ = 공백 문자 1개 이상 연속(자바 문자열 안에서는 \를 두 번 써서 "\\s+"). 표기만 다른 같은 주소가 다른 키가 되지 않게 한다.
        // 예) " 서울특별시  강남구 대치동   316 " → "서울특별시 강남구 대치동 316"
        String key = address.strip().replaceAll("\\s+", " ");

        // 캐시 조회. SUCCESS와 NOT_FOUND는 적중이라 카카오를 부르지 않고 바로 반환한다.
        // FAILED는 적중으로 보지 않는다 → 아래로 내려가 다시 호출한다(일시적 오류일 수 있으므로).
        Optional<GeocodeResult> cached = geocodeCache.find(key);

        if(cached.isPresent() && cached.get().status() != GeocodeStatus.FAILED ) {
            return cached.get();
        }

        // try 안과 catch 안 양쪽에서 값을 넣고 그 뒤(save)에서 쓰기 위해 바깥에 선언만 해 둔다.
        // 자바 컴파일러는 모든 경로에서 값이 들어가는지 검사하므로, 한쪽이라도 빠지면 컴파일 에러가 난다.
        GeocodeResult result;

        try {
            KakaoAddressResponse response =  kakaoGeoCodeClient.searchAddress(key);
            List<KakaoAddressResponse.Document> documents = response.documents();
            // documents가 비어 있음 = 카카오가 "그런 주소 없음"이라고 정상 응답한 것 → NOT_FOUND(호출 실패가 아님).
            // documents가 null이면 NullPointerException이 나서 아래 catch가 FAILED로 처리한다.
            if(documents.isEmpty()) {
                result = new GeocodeResult(GeocodeStatus.NOT_FOUND, null, null);
            } else {
                // 결정 54 측정용: similar(기본) 검색은 비슷한 주소도 결과로 준다. 결과가 여러 개인 주소가 얼마나 되는지
                // 로그로 세어 보고, 많으면 analyze_type=exact를 검토한다. {}에는 뒤의 값들이 순서대로 들어간다.
                if (documents.size() > 1) {
                    log.info("지오코딩 결과 {}건 : {}", documents.size(), key);
                }
                // 첫 번째 결과를 쓴다. x = 경도(lng), y = 위도(lat). 순서가 바뀌면 좌표가 엉뚱한 곳에 찍힌다.
                KakaoAddressResponse.Document doc = documents.get(0);
                result = new GeocodeResult(GeocodeStatus.SUCCESS, Double.parseDouble(doc.x()), Double.parseDouble(doc.y()));
            }
        } catch (Exception e) {
            // 호출 실패(401 잘못된 키, 429 쿼터 초과, 네트워크 오류 등). 어떤 주소가 왜 실패했는지 남겨야 원인을 추적할 수 있다.
            // 카카오 키는 헤더로 가서 예외 메시지에 들어가지 않으므로 메시지를 그대로 남겨도 된다.
            log.warn("지오코딩 호출 실패 : {} ({}: {})", key, e.getClass().getSimpleName(), e.getMessage());
            result = new GeocodeResult(GeocodeStatus.FAILED, null, null);
        }

        // SUCCESS·NOT_FOUND·FAILED 모두 저장한다. FAILED도 남겨 두면 어떤 주소가 몇 번 실패했는지(attempt_count) 알 수 있다.
        geocodeCache.save(key, result);
        return result;
    }
}

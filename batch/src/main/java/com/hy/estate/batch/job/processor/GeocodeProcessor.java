package com.hy.estate.batch.job.processor;

import com.hy.estate.batch.geocode.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.stereotype.Component;

/**
 * [흐름 Step 3 - Processor] 단지 주소로 좌표를 묻는다.
 *
 *   입력  GeocodeTarget("11680-218", "서울특별시", "강남구", "대치동 316", "삼성로 212")
 *   1. "서울특별시 강남구 대치동 316"으로 조회
 *   2. 지번이 없거나 NOT_FOUND(없는 주소)면 → "서울특별시 강남구 삼성로 212"로 한 번 더 (결정 52)
 *   3. SUCCESS면 GeocodedComplex(좌표)를 돌려주고, 아니면 null
 *   출력  GeocodedComplex("11680-218", 37.4975, 127.0654)
 *
 * - 카카오 호출과 캐시는 GeocodeService가 한다. 여기서는 "어떤 주소를 어떤 순서로 물을지"만 정한다(결정 58).
 *   같은 주소는 캐시에 있으면 카카오를 부르지 않는다. 2026-12-30 두 번째 실행에서 카카오 호출 0회.
 * - FAILED(네트워크 오류, 429, 잘못된 키)일 때는 도로명으로 다시 묻지 않는다.
 *   그런 오류는 주소를 바꿔도 똑같이 실패해서 호출 수만 두 배가 된다.
 * - null을 돌려주면 Spring Batch가 그 단지를 Writer로 보내지 않고 filter_count에 센다(필터링).
 *   예외를 던지지 않으므로 단지 하나가 실패해도 Step 전체가 멈추지 않는다. 그 단지는 location이 NULL로 남아 다음 실행에서 재시도된다.
 * - @Component: 스프링이 이 객체를 만들어 보관하고, JobConfig.geocodeStep(...)의 파라미터로 넣어 준다.
 * - @RequiredArgsConstructor(Lombok): final 필드(geocodeService)를 받는 생성자를 자동으로 만든다.
 */
@Component
@RequiredArgsConstructor
public class GeocodeProcessor implements ItemProcessor<GeocodeTarget, GeocodedComplex> {

    private final GeocodeService geocodeService;

    /**
     * @param target Reader가 내준 단지 하나
     * @return 좌표를 찾았으면 GeocodedComplex, 못 찾았으면 null(Writer로 가지 않음)
     */
    @Override
    public @Nullable GeocodedComplex process(GeocodeTarget target) throws Exception {
        // "서울특별시 강남구 " — 뒤에 지번이나 도로명을 붙여 전체 주소를 만든다
        String prefix = target.sidoName() + " " + target.sggName() + " ";

        // 1. 지번 주소로 조회 (지번이 없으면 건너뛰고 result는 null로 남는다)
        GeocodeResult result = null;
        if (target.jibunAddress() != null) {
            result = geocodeService.geocode(prefix + target.jibunAddress());
        }

        // 2. 지번이 없었거나 "없는 주소"였을 때만 도로명으로 한 번 더. FAILED는 다시 묻지 않는다.
        boolean tryRoad = result == null || result. status() == GeocodeStatus.NOT_FOUND;
        if (tryRoad && target.roadAddress() != null) {
            result = geocodeService.geocode(prefix + target.roadAddress());
        }

        // 3. 결과가 "없거나(null)" "성공이 아니면" 버린다.
        //    주의: 여기를 result != null로 쓰면 좌표를 찾은 단지가 전부 버려진다(2026-12-30 첫 실행에서 filter 161, write 0).
        if (result == null || result.status() != GeocodeStatus.SUCCESS) {
            return null;
        }
        return new GeocodedComplex(target.aptSeq(), result.lat(), result.lng());
    }
}

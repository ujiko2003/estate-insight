package com.hy.estate.batch.client;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;

// 실제 카카오 응답(2026-12-23 저장)을 record로 읽어 필요한 값이 제자리에 들어가는지 확인한다.
// RestClient의 .body(KakaoAddressResponse.class)도 내부에서 같은 Jackson 매핑을 쓴다.
class KakaoAddressResponseTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private KakaoAddressResponse read(String path) throws IOException {
        try (InputStream in = KakaoAddressResponseTest.class.getResourceAsStream(path)) {
            return jsonMapper.readValue(in, KakaoAddressResponse.class);
        }
    }

    @Test
    void 찾은_주소는_결과_1건과_경도_위도를_읽는다() throws IOException {
        // 서울특별시 강남구 대치동 316 (은마아파트)
        KakaoAddressResponse response = read("/kakao/address-found.json");

        assertThat(response.documents()).hasSize(1);
        // x = 경도, y = 위도. 최상위 x, y를 읽어야 한다(road_address 안의 x, y는 출입구 위치라 값이 다르다)
        assertThat(response.documents().get(0).x()).isEqualTo("127.065443830953");
        assertThat(response.documents().get(0).y()).isEqualTo("37.4975398441337");
    }

    @Test
    void 없는_주소는_빈_목록이다() throws IOException {
        // 서울특별시 강남구 없는동 99999
        KakaoAddressResponse response = read("/kakao/address-not-found.json");

        assertThat(response.documents()).isEmpty();
    }
}

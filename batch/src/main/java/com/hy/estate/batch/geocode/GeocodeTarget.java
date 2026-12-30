package com.hy.estate.batch.geocode;

/**
 * [geocodeStep - Reader가 내주는 것] 좌표를 채울 단지 하나. DB에서 읽은 한 줄을 담는 그릇이다.
 *
 * 예) GeocodeTarget("11680-218", "서울특별시", "강남구", "대치동 316", "삼성로 212")
 *     → Processor가 "서울특별시 강남구 대치동 316"으로 조립해 조회한다.
 *
 * - aptSeq: 단지 번호(apt_complex PK). Writer가 어느 행을 UPDATE할지 정할 때 쓴다.
 * - sidoName, sggName: region 테이블에서 JOIN해 온 값. 단지 주소에는 "대치동 316"까지만 있어서
 *   카카오가 정확히 찾도록 앞에 붙인다(결정 52).
 * - jibunAddress, roadAddress: 둘 중 하나가 null일 수 있다. Processor가 null을 확인하고 쓴다.
 * - record: 값만 담는 불변 클래스. 생성자·getter(aptSeq())·equals·toString을 자바가 자동으로 만든다.
 */
public record GeocodeTarget(
        String aptSeq,
        String sidoName,
        String sggName,
        String jibunAddress,
        String roadAddress
        ) {
}

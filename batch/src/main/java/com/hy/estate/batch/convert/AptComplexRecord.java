package com.hy.estate.batch.convert;

/**
 * apt_complex 테이블 한 행에 들어갈 값. AptTradeItemConverter.toComplex()가 만든다.
 * 필드 이름이 RawKeyWriter SQL의 :파라미터 이름과 같아야 한다(:aptSeq ← aptSeq()).
 *
 * 예) ("11680-218", "은마", "11680", "10600", "대치동", "대치동 316", "삼성로 212", 1979)
 *
 * location(좌표)은 없다. API 응답에 좌표가 없어서, 1-7 지오코딩이 주소로 좌표를 찾아 따로 채운다.
 */
public record AptComplexRecord(
        String aptSeq,
        String aptName,
        String sggCode,
        String umdCode,
        String umdName,
        String jibunAddress,
        String roadAddress,
        Integer buildYear
) {
}

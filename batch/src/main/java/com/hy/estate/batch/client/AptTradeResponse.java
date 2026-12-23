package com.hy.estate.batch.client;


import tools.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import tools.jackson.dataformat.xml.annotation.JacksonXmlProperty;

import java.util.List;

/**
 * API 응답 XML과 "같은 모양"으로 만든 record. Jackson이 태그 이름과 필드 이름을 짝지어 값을 넣는다.
 *
 *   <response>               → AptTradeResponse
 *     <header>               →   Header(resultCode, resultMsg)
 *     <body>                 →   Body(items, numOfRows, pageNo, totalCount)
 *       <items>              →     Items(item)
 *         <item>...</item>   →       List<Item>  (같은 태그가 여러 번 반복)
 *
 * - 맨 바깥 <response> 태그 이름은 보지 않는다(readValue에 AptTradeResponse.class를 줬으므로).
 * - 필드 이름은 API 태그 이름(aptNm, umdCd ...)을 대소문자까지 그대로 쓴다. 다르면 값이 null이 된다.
 * - 태그 순서와 필드 순서는 달라도 된다. 이름으로 짝짓고, 값을 다 모은 뒤 생성자를 한 번 호출한다.
 * - record에 없는 태그(landCd, estateAgentSggNm 등)는 Jackson 3 기본 설정상 조용히 무시된다.
 */
public record AptTradeResponse(Header header, Body body) {

    /** resultCode "000"이면 정상이고, 그 외는 에러다(AptTradeXmlParser에서 예외 처리). */
    public record Header(String resultCode, String resultMsg) {

    }

    /**
     * totalCount = 그 달 전체 건수(이 페이지 건수가 아님). 페이지 수 계산에 쓴다.
     * 숫자 태그라 Integer로 선언하면 Jackson이 "125" → 125로 바꿔 준다.
     */
    public record Body(Items items, Integer numOfRows, Integer pageNo, Integer totalCount) {

    }

    /**
     * XML에는 배열이 없고 같은 태그를 반복한다: <items><item>..</item><item>..</item></items>
     * - @JacksonXmlProperty(localName = "item"): List의 각 원소가 <item> 태그에서 온다.
     * - @JacksonXmlElementWrapper(useWrapping = false): List를 감싸는 태그가 따로 없다는 뜻.
     *   기본값(true)이면 <item><item>..</item></item>처럼 한 겹 더 감싸져 있다고 기대해서 목록을 제대로 못 읽는다.
     *   감싸는 역할은 이미 바깥 <items>(= 이 Items record)가 한다.
     */
    public record Items(
            @JacksonXmlElementWrapper(useWrapping = false)
            @JacksonXmlProperty(localName = "item")
            List<Item> item) {

    }

    /**
     * <item> 1개 = 거래 1건. 단지 정보와 거래 정보가 섞여 있다.
     * 모든 필드를 String으로 받는다. dealAmount "335,000"(쉼표)이나 빈 값 " "(공백) 때문에 Jackson 단계에서
     * 숫자로 바꾸면 실패하기 때문이다. 정리는 AptTradeFieldParser·AptTradeItemConverter가 한다.
     */
    public record Item(
            // 단지
            String aptSeq, String aptNm, String buildYear,
            // 위치
            String sggCd, String umdCd, String umdNm, String jibun, String bonbun, String bubun,
            String roadNm, String roadNmBonbun, String roadNmBubun,
            // 거래
            String dealYear, String dealMonth, String dealDay, String dealAmount,
            String excluUseAr, String floor, String aptDong,
            // 거래 유형
            String dealingGbn, String buyerGbn, String slerGbn,
            // 등기, 해제
            String rgstDate, String cdealType, String cdealDay) {
    }


}

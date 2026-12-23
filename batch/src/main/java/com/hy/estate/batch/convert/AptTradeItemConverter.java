package com.hy.estate.batch.convert;

import com.hy.estate.batch.client.AptTradeResponse;
import com.hy.estate.batch.util.AptTradeFieldParser;
import com.hy.estate.batch.util.TradeKeyGenerator;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * API 응답 1건(Item: 전부 문자열, 단지와 거래가 섞여 있음) → DB 모양의 record 2개로 나누는 변환기.
 *
 *   Item(aptSeq="11680-218", aptNm="은마", buildYear="1979", dealAmount="315,000", floor="8", ...)
 *     ├─ toComplex → AptComplexRecord("11680-218", "은마", ..., 1979)
 *     └─ toTrade   → AptTradeRecord(tradeKey, "11680-218", 2026-10-27, 315000, 76.79, 8, ...)
 *
 * - 상태(필드)가 없어서 모든 메서드가 static이다. 스프링 빈이 아니며 new 없이 클래스 이름으로 부른다.
 * - DB 없이 단위 테스트할 수 있게, 응답 필드만으로 변환한다(region 테이블을 조회하지 않음).
 * - 필수 값이 비면 예외 → 그 달 처리가 FAILED. 선택 값이 비면 null.
 */
public class AptTradeItemConverter {

    /**
     * 도로명 주소 조립. ("삼성로", "00212", "00000") → "삼성로 212", 부번이 있으면 "도곡로78길 22-3".
     * Integer.parseInt로 앞의 0을 떼고, 부번이 0이면 생략한다. 도로명이나 본번이 없으면 null.
     */
    private static String roadAddress(String roadNm, String roadNmBonbun, String roadNmBubun) {
        String name = AptTradeFieldParser.blankToNull(roadNm);
        String bonbun = AptTradeFieldParser.blankToNull(roadNmBonbun);

        if (name == null || bonbun == null) return null;

        String bubun = AptTradeFieldParser.blankToNull(roadNmBubun);

        String address = name + " " + Integer.parseInt(bonbun);
        if (bubun != null && Integer.parseInt(bubun) != 0) {
            address = address + "-" + Integer.parseInt(bubun);     // "00003" → 3
        }
        return address;
    }

    /** 지번 주소 조립. ("대치동", "316") → "대치동 316". 둘 중 하나라도 없으면 null. 1-7 지오코딩의 입력으로 쓴다. */
    private static String jibunAddress(String umdNm, String jibun) {
        String name = AptTradeFieldParser.blankToNull(umdNm);
        String address = AptTradeFieldParser.blankToNull(jibun);
        if (name == null || address == null) return null;
        return name + " " + address;
    }

    /** 비어 있으면 안 되는 값 검사. 앞뒤 공백을 뗀 값을 돌려주고, 비었으면 필드 이름과 원래 값을 담아 예외를 던진다. */
    private static String requireText(String raw, String fieldName) {
        String value = AptTradeFieldParser.blankToNull(raw);
        if (value == null) {
            throw new IllegalArgumentException(fieldName + "이(가) 비어있습니다 : '" + raw + "'");
        }
        return value;
    }

    /**
     * 단지 정보만 골라낸다. aptSeq·aptNm·sggCd는 필수(없으면 예외), 나머지는 없으면 null.
     * buildYear는 "비면 null, 있으면 정수" 규칙이 층과 같아서 parseFloor를 재사용한다.
     */
    public static AptComplexRecord toComplex(AptTradeResponse.Item item) {
        String aptSeq = requireText(item.aptSeq(),"aptSeq");
        String aptName = requireText(item.aptNm(),"aptName");
        String sggCode = requireText(item.sggCd(),"sggCode");
        String umdCode = AptTradeFieldParser.blankToNull(item.umdCd());
        String umdName = AptTradeFieldParser.blankToNull(item.umdNm());
        String jibunAddress = jibunAddress(item.umdNm(), item.jibun());
        String roadAddress = roadAddress(item.roadNm(), item.roadNmBonbun(), item.roadNmBubun());
        Integer buildYear = AptTradeFieldParser.parseFloor(item.buildYear());

        return new AptComplexRecord(aptSeq, aptName, sggCode, umdCode, umdName, jibunAddress, roadAddress, buildYear);
    }

    /**
     * 거래 정보를 골라 DB 타입으로 변환하고 tradeKey를 만든다.
     * tradeKey는 반드시 "변환이 끝난 값"으로 만든다. 원본 문자열(" 315,000", "76.790")로 만들면
     * 표기만 다른 같은 거래가 서로 다른 키가 되어 중복 저장된다.
     */
    public static AptTradeRecord toTrade(AptTradeResponse.Item item) {
        String aptSeq = requireText(item.aptSeq(),"aptSeq");
        String sggCode = requireText(item.sggCd(),"sggCode");
        LocalDate dealDate = AptTradeFieldParser.parseDealDate(item.dealYear(),item.dealMonth(),item.dealDay());
        Integer dealAmount = AptTradeFieldParser.parseDealAmount(item.dealAmount());
        BigDecimal exclusiveArea = AptTradeFieldParser.parseArea(item.excluUseAr());
        Integer floor = AptTradeFieldParser.parseFloor(item.floor());
        String aptDong = AptTradeFieldParser.blankToNull(item.aptDong());
        String dealingType = AptTradeFieldParser.blankToNull(item.dealingGbn());
        String buyerType = AptTradeFieldParser.blankToNull(item.buyerGbn());
        String sellerType = AptTradeFieldParser.blankToNull(item.slerGbn());
        LocalDate registeredDate = AptTradeFieldParser.parseShortDate(item.rgstDate());
        boolean cancelled = AptTradeFieldParser.parseCancelled(item.cdealType());
        LocalDate cancelledDate = AptTradeFieldParser.parseShortDate(item.cdealDay());
        String tradeKey = TradeKeyGenerator.generate(aptSeq,dealDate,floor,exclusiveArea,dealAmount,aptDong);


        return new AptTradeRecord(tradeKey, aptSeq, sggCode, dealDate, dealAmount, exclusiveArea, floor, aptDong, dealingType, buyerType, sellerType, registeredDate, cancelled, cancelledDate);
    }
}

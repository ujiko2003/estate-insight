package com.hy.estate.batch.util;

/**
 * 수집 대상 1개 = (지역, 계약년월). collectStep의 Reader가 내주는 item 타입이고, Processor의 입력이다.
 * 예) CollectTarget("11680", "202610") = 강남구 2026년 10월 계약분
 */
public record CollectTarget(String sggCode, String dealYm) {
}

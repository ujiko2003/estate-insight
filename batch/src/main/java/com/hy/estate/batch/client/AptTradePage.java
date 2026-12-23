package com.hy.estate.batch.client;

import java.util.List;

/**
 * 파싱 결과 중 Processor가 실제로 쓰는 것만 추린 record.
 * AptTradeResponse는 response → body → items → item처럼 깊어서, 꺼내 쓰기 쉽게 평평하게 만든 것이다.
 *
 * @param totalCount 그 달 전체 건수
 * @param items      이 페이지의 거래 목록(거래가 없으면 빈 List, null이 아님)
 */
public record AptTradePage(int totalCount, List<AptTradeResponse.Item> items) {
}

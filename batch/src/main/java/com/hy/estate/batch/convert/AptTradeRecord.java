package com.hy.estate.batch.convert;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * apt_trade 테이블 한 행에 들어갈 값. AptTradeItemConverter.toTrade()가 만든다.
 * 필드 이름 = RawKeyWriter SQL의 :파라미터 이름. (DB is_cancelled ↔ 필드 cancelled만 이름이 다르다)
 *
 * - tradeKey: 거래 지문(SHA-256 hex 64자). upsert 기준.
 * - dealAmount: 만원 단위 정수. "315,000" → 315000 (= 31.5억)
 * - exclusiveArea: 전용면적 ㎡, 소수 둘째 자리 반올림 (DB NUMERIC(8,2))
 * - registeredDate / cancelledDate: 처음엔 null이었다가 재수집 때 채워질 수 있다 → upsert의 UPDATE 대상
 * - cancelled: 해제 여부 (API cdealType이 "O"면 true)
 */
public record AptTradeRecord(
        String tradeKey,
        String aptSeq,
        String sggCode,
        LocalDate dealDate,
        Integer dealAmount,
        BigDecimal exclusiveArea,
        Integer floor,
        String aptDong,
        String dealingType,
        String buyerType,
        String sellerType,
        LocalDate registeredDate,
        boolean cancelled,
        LocalDate cancelledDate
) {
}

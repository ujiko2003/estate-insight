package com.hy.estate.batch.job;

import com.hy.estate.batch.convert.AptComplexRecord;
import com.hy.estate.batch.convert.AptTradeRecord;

import java.util.List;

/**
 * Processor → Writer로 넘기는 상자. 대상(지역, 월) 1개를 처리한 결과다.
 *
 * @param sggCode        시군구 코드 "11680"
 * @param dealYm         계약년월 "202610"
 * @param rawKey         원본 저장 폴더의 상대 경로 "apt-trade/sgg=11680/deal_ym=202610/run_date=2026-12-24/"
 *                       → ingest_status.raw_s3_key에 기록된다
 * @param totalCount     API가 알려준 그 달 전체 건수 (6단계에서 ingest_status.total_count에 쓸 예정)
 * @param complexRecords aptSeq로 중복 제거된 단지 목록 → apt_complex upsert
 * @param tradeRecords   tradeKey로 중복 제거된 거래 목록 → apt_trade upsert
 *                       같은 키 쌍 때문에 totalCount보다 적을 수 있다(2026-12 데이터: 388 vs 376).
 * @param errorMessage
 *
 * record: Kotlin data class와 비슷하다. 생성자·접근자(sggCode())·equals·toString이 자동으로 생기고 값을 바꿀 수 없다.
 * 이름은 "원본 저장 결과"만 담던 시절에 지은 것이라 지금 역할(수집·변환 결과)보다 좁다.
 */
public record RawSaveResult(
        String sggCode,
        String dealYm,
        String rawKey,
        int totalCount,
        List<AptComplexRecord> complexRecords,
        List<AptTradeRecord> tradeRecords,
        String errorMessage
) {
}

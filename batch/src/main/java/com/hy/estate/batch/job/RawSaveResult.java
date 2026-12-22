package com.hy.estate.batch.job;

import com.hy.estate.batch.convert.AptComplexRecord;
import com.hy.estate.batch.convert.AptTradeRecord;

import java.util.List;

public record RawSaveResult(
        String sggCode,
        String dealYm,
        String rawKey,
        int totalCount,
        List<AptComplexRecord> complexRecords,
        List<AptTradeRecord> tradeRecords
) {
}

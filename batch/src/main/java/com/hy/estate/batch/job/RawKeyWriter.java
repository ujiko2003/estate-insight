package com.hy.estate.batch.job;

import com.hy.estate.batch.convert.AptComplexRecord;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SimplePropertySqlParameterSource;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Component;


@Component
@StepScope
public class RawKeyWriter implements ItemWriter<RawSaveResult> {

    private static final String UPDATE_SQL = """
            UPDATE ingest_status
            SET raw_s3_key = ?
            WHERE sgg_code = ? AND deal_ym = ?
            """;

    private static final String UPSERT_COMPLEX_SQL = """
            INSERT INTO apt_complex (apt_seq, apt_name,sgg_code, umd_code, umd_name, jibun_address, road_address, build_year)
            VALUES (:aptSeq, :aptName, :sggCode, :umdCode, :umdName, :jibunAddress, :roadAddress, :buildYear)
            ON CONFLICT (apt_seq) DO UPDATE SET
                apt_name = EXCLUDED.apt_name,
                sgg_code = EXCLUDED.sgg_code,
                umd_code = EXCLUDED.umd_code,
                umd_name = EXCLUDED.umd_name,
                jibun_address = EXCLUDED.jibun_address,
                road_address = EXCLUDED.road_address,
                build_year = EXCLUDED.build_year,
                updated_at = now()
            WHERE (apt_complex.apt_name, apt_complex.sgg_code, apt_complex.umd_code, apt_complex.umd_name,
             apt_complex.jibun_address, apt_complex.road_address, apt_complex.build_year)
                IS DISTINCT FROM (EXCLUDED.apt_name, EXCLUDED.sgg_code, EXCLUDED.umd_code, EXCLUDED.umd_name,
                 EXCLUDED.jibun_address, EXCLUDED.road_address, EXCLUDED.build_year)
            """;

    private static final String UPSERT_TRADE_SQL = """
            INSERT INTO apt_trade (trade_key, apt_seq, sgg_code, deal_date, deal_amount, exclusive_area, floor, apt_dong, dealing_type, buyer_type, seller_type, registered_date, is_cancelled, cancelled_date)
            VALUES (:tradeKey, :aptSeq, :sggCode, :dealDate, :dealAmount, :exclusiveArea, :floor, :aptDong, :dealingType, :buyerType, :sellerType, :registeredDate, :cancelled, :cancelledDate)
            ON CONFLICT (trade_key) DO UPDATE SET
                apt_seq = EXCLUDED.apt_seq,
                sgg_code = EXCLUDED.sgg_code,
                deal_date = EXCLUDED.deal_date,
                deal_amount = EXCLUDED.deal_amount,
                exclusive_area = EXCLUDED.exclusive_area,
                floor = EXCLUDED.floor,
                apt_dong = EXCLUDED.apt_dong,
                dealing_type = EXCLUDED.dealing_type,
                buyer_type = EXCLUDED.buyer_type,
                seller_type = EXCLUDED.seller_type,
                registered_date = EXCLUDED.registered_date,
                is_cancelled = EXCLUDED.is_cancelled,
                cancelled_date = EXCLUDED.cancelled_date,
                updated_at = now()
            WHERE (apt_trade.apt_seq, apt_trade.sgg_code, apt_trade.deal_date, apt_trade.deal_amount,
            apt_trade.exclusive_area, apt_trade.floor, apt_trade.apt_dong, apt_trade.dealing_type, apt_trade.buyer_type, apt_trade.seller_type, apt_trade.registered_date, apt_trade.is_cancelled, apt_trade.cancelled_date
            )
                IS DISTINCT FROM (EXCLUDED.apt_seq, EXCLUDED.sgg_code, EXCLUDED.deal_date, EXCLUDED.deal_amount,
                EXCLUDED.exclusive_area, EXCLUDED.floor, EXCLUDED.apt_dong, EXCLUDED.dealing_type, EXCLUDED.buyer_type, EXCLUDED.seller_type, EXCLUDED.registered_date, EXCLUDED.is_cancelled, EXCLUDED.cancelled_date
                )
            """;

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    public RawKeyWriter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.namedParameterJdbcTemplate = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    @Override
    public void write(Chunk<? extends RawSaveResult> chunk) throws Exception {
        for (RawSaveResult result : chunk) {
            SqlParameterSource[] parameterSource = result.complexRecords().stream()
                            .map(SimplePropertySqlParameterSource::new)
                                    .toArray(SqlParameterSource[]::new);

            SqlParameterSource[] tradeParameterSource = result.tradeRecords().stream()
                            .map(SimplePropertySqlParameterSource::new)
                                    .toArray(SqlParameterSource[]::new);

            namedParameterJdbcTemplate.batchUpdate(UPSERT_COMPLEX_SQL, parameterSource);
            namedParameterJdbcTemplate.batchUpdate(UPSERT_TRADE_SQL,tradeParameterSource);
            jdbcTemplate.update(UPDATE_SQL,result.rawKey(),result.sggCode(),result.dealYm());
        }
    }
}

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


/**
 * [흐름 Step 2 - Writer] Processor가 만든 RawSaveResult를 받아 DB에 쓴다.
 *
 *   성공 결과: ① 단지 upsert(apt_complex) → ② 거래 upsert(apt_trade) → ③ ingest_status를 DONE으로
 *   실패 결과: upsert 없이 ingest_status를 FAILED로 (errorMessage가 있으면 실패 결과)
 *   단지가 먼저인 이유: apt_trade.apt_seq가 apt_complex(apt_seq)를 가리키는 FK라서,
 *   단지가 없는 거래를 넣으면 FK 위반 에러가 난다.
 *
 * ingest_status 상태 전이 (IN_PROGRESS는 쓰지 않는다)
 *   PENDING (PrepareTargetsTasklet) ──성공──▶ DONE    total_count, saved_count, collected_at 기록
 *                                   └─실패──▶ FAILED  last_error 기록, 건수는 NULL, collected_at은 마지막 성공 시각 유지
 *
 * - ItemWriter<RawSaveResult>: Chunk Step의 마지막 칸. chunk(1)이라 write()에 item이 1개씩 들어온다.
 * - write()가 끝나면 스프링 배치가 트랜잭션을 커밋한다. 중간에 예외가 나면 ①②③이 모두 롤백된다.
 *   그래서 DONE이 기록돼 있다는 것 자체가 "그 달 단지·거래가 다 들어갔다"는 증거다.
 * - 이 Writer 안에서 난 예외(SQL 오류, DB 장애)는 Processor의 try-catch 밖이라 잡히지 않는다.
 *   그 경우 Step 전체가 멈추고 chunk가 롤백되어 FAILED도 남지 않는다(상태는 PENDING). Job은 FAILED로 끝난다.
 * - ? 개수와 update() 인자 개수가 다르면 컴파일은 되고 실행할 때 DB가 거부한다
 *   ("매개 변수 4에 대해 지정된 값이 없습니다", "열 인덱스가 범위를 벗어났습니다"). SQL을 고치면 인자도 같이 확인할 것.
 * - JPA 대신 SQL(JdbcTemplate)을 쓰는 이유: PostgreSQL의 ON CONFLICT upsert를 그대로 쓰고,
 *   수백 건을 batchUpdate로 한 번에 보내기 위해서다.
 * - 클래스 이름은 raw_s3_key만 기록하던 시절의 것이라 지금 역할보다 좁다.
 */
@Component
@StepScope
public class RawKeyWriter implements ItemWriter<RawSaveResult> {

    /**
     * ③ 성공 기록. 단지·거래 upsert와 같은 트랜잭션의 맨 마지막에 실행된다.
     * ? 순서: (rawKey, totalCount, saved_count, sggCode, dealYm)
     * - saved_count = 중복 제거된 거래 record 수(tradeRecords.size()). DB 실제 행 수와 같다.
     *   batchUpdate 반환값은 "바뀐 행 수"라 재수집한 날 0이 되므로 쓰지 않는다.
     *   total_count(API 원본 건수)와는 같은 키 쌍만큼 다를 수 있다(202610: 180 vs 175).
     * - last_error = NULL: 어제 FAILED였던 달이 오늘 성공하면 지난 에러를 지운다.
     */
    private static final String UPDATE_SQL = """
            UPDATE ingest_status
            SET raw_s3_key = ?,
                status = 'DONE',
                total_count = ?,
                saved_count = ?,
                last_error = NULL,
                collected_at = now()
            WHERE sgg_code = ? AND deal_ym = ?
            """;

    /**
     * ① 단지 upsert. :이름 자리에는 AptComplexRecord의 같은 이름 접근자 값이 들어간다(:aptSeq ← record.aptSeq()).
     *
     * - ON CONFLICT (apt_seq): 같은 apt_seq(PK)가 이미 있으면 INSERT 대신 DO UPDATE로 간다.
     * - EXCLUDED: "방금 넣으려다 충돌로 막힌 새 값". EXCLUDED.apt_name = 이번에 API에서 온 단지명.
     * - WHERE (...) IS DISTINCT FROM (...): 7개 컬럼 중 하나라도 다를 때만 UPDATE한다.
     *     값이 같으면 아무것도 하지 않는다 → updated_at이 "값이 실제로 바뀐 시각"이 된다.
     *     <> 대신 IS DISTINCT FROM을 쓰는 이유: NULL <> NULL은 true가 아니라 NULL(모름)이라 비교가 틀어진다.
     * - location(좌표)·created_at은 INSERT·SET 어디에도 없다.
     *     location은 1-7 지오코딩이 채울 값이라 매일 NULL로 덮어쓰면 안 되고, created_at은 최초 저장 시각이다.
     */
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

    /**
     * ② 거래 upsert. 단지 SQL과 구조가 같고, 충돌 기준만 trade_key(UNIQUE)다.
     *
     * - trade_key: API에 거래 ID가 없어서 (단지, 계약일, 층, 면적, 금액, 동)으로 만든 SHA-256 지문(TradeKeyGenerator).
     *   해제 여부는 키에 넣지 않는다 → 같은 거래가 나중에 해제로 바뀌어 오면 새 행이 아니라 이 UPDATE로 반영된다.
     * - id(BIGSERIAL)는 DB가 자동으로 번호를 매기므로 넣지 않는다.
     * - DB 컬럼은 is_cancelled인데 record 필드는 cancelled라서 파라미터는 :cancelled다.
     * - 2026-12-24 재수집 결과: 376건 중 값이 바뀐 10건만 UPDATE되고 나머지 366건은 그대로였다.
     */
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

    /**
     * 실패 기록. ? 순서: (errorMessage, sggCode, dealYm)
     * - total_count, saved_count → NULL: "이번 실행에서 받은 것 없음". 지난 성공 값이 남아 있으면
     *   "FAILED인데 175건 저장"처럼 오해를 부른다.
     * - raw_s3_key는 건드리지 않는다: 403 같은 HTTP 오류는 원본 저장 전에 실패해서 이번 실행 폴더가 없다.
     *   덮어쓰면 마지막으로 성공한 원본 위치를 잃는다.
     * - collected_at도 건드리지 않는다 → "마지막으로 성공한 시각"이라는 의미가 된다.
     */
    private static final String FAIL_SQL = """
            UPDATE ingest_status
            SET status = 'FAILED',                
                last_error = ?,
                total_count = NULL,
                saved_count = NULL
            WHERE sgg_code = ? AND deal_ym = ?
            """;

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    /**
     * - JdbcTemplate: Boot가 DataSource(application.yml의 DB 접속 정보)로 자동 생성해 주입한다. ? 위치 파라미터 방식.
     * - NamedParameterJdbcTemplate: 같은 JdbcTemplate을 감싸서 :이름 파라미터를 쓸 수 있게 한다.
     *   컬럼이 14개인 거래 SQL에서 순서 실수(같은 Integer 타입인 floor와 dealAmount가 뒤바뀌는 등)를 막기 위해 쓴다.
     */
    public RawKeyWriter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.namedParameterJdbcTemplate = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    /**
     * @param chunk 이번 chunk의 item 묶음. chunk(1)이라 RawSaveResult 1개(= 지역×월 1개)가 들어 있다.
     */
    @Override
    public void write(Chunk<? extends RawSaveResult> chunk) throws Exception {
        for (RawSaveResult result : chunk) {

            // 실패 결과(Processor가 예외를 잡아 errorMessage를 채워 보낸 것)면 FAILED만 기록하고 이 item은 끝.
            // continue: for문의 다음 바퀴로 바로 넘어간다 → 아래 upsert와 DONE 기록을 건너뛴다.
            if(result.errorMessage() != null) {
                jdbcTemplate.update(FAIL_SQL,
                        result.errorMessage(),result.sggCode(),result.dealYm());
                continue;
            }

            // record 목록 → SQL 파라미터 배열.
            // SimplePropertySqlParameterSource(record): SQL에서 :aptSeq를 만나면 record.aptSeq()를 불러 값을 준다.
            // stream().map(...).toArray(...)는 Kotlin의 list.map { ... }.toTypedArray()와 같다.
            SqlParameterSource[] parameterSource = result.complexRecords().stream()
                            .map(SimplePropertySqlParameterSource::new)
                                    .toArray(SqlParameterSource[]::new);

            SqlParameterSource[] tradeParameterSource = result.tradeRecords().stream()
                            .map(SimplePropertySqlParameterSource::new)
                                    .toArray(SqlParameterSource[]::new);

            // batchUpdate: 같은 SQL을 값만 바꿔 여러 번 실행하되, DB에 한 묶음으로 보내 왕복 횟수를 줄인다.
            // 반환값(int[])은 행마다 "실제로 바뀐 행 수"다(INSERT·UPDATE면 1, WHERE에 걸려 건너뛰면 0).
            // 그래서 저장 건수 집계에 쓰면 안 된다(재수집한 날은 대부분 0).
            // ① 단지 → ② 거래 순서가 중요하다(FK).
            namedParameterJdbcTemplate.batchUpdate(UPSERT_COMPLEX_SQL, parameterSource);
            namedParameterJdbcTemplate.batchUpdate(UPSERT_TRADE_SQL,tradeParameterSource);
            jdbcTemplate.update(UPDATE_SQL,result.rawKey(), result.totalCount(),
                    result.tradeRecords().size(), result.sggCode(),result.dealYm());
        }
    }
}

package com.hy.estate.batch.job;

import com.hy.estate.batch.geocode.GeocodeTarget;
import com.hy.estate.batch.geocode.GeocodedComplex;
import com.hy.estate.batch.job.processor.FetchRawProcessor;
import com.hy.estate.batch.job.processor.GeocodeProcessor;
import com.hy.estate.batch.job.writer.GeocodeWriter;
import com.hy.estate.batch.job.writer.RawKeyWriter;
import com.hy.estate.batch.util.CollectTarget;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ItemReader;
import org.springframework.batch.infrastructure.item.support.ListItemReader;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.ArrayList;
import java.util.List;

/**
 * [배치 설계도] Job과 Step을 "조립"만 하는 설정 클래스. 여기서 실제 일은 하지 않는다.
 *
 *   Job: aptTradeDataJob
 *    ├─ Step 1 prepareTargetsStep (Tasklet: 한 번 실행하고 끝)
 *    │     PrepareTargetsTasklet: ingest_status에 PENDING 기록, 대상 목록을 Job 메모장에 저장
 *    ├─ Step 2 collectStep (Chunk: 읽기 → 가공 → 쓰기를 대상 개수만큼 반복)
 *    │     Reader    collectTargetReader : 메모장의 "11680|202610" → CollectTarget
 *    │     Processor FetchRawProcessor   : API 호출 → 원본 저장 → 파싱 → 단지·거래 record로 변환
 *    │     Writer    RawKeyWriter        : 단지 upsert → 거래 upsert → ingest_status DONE (실패 결과면 FAILED만)
 *    └─ Step 3 geocodeStep (Chunk: 좌표 없는 단지 10개씩)
 *          Reader    geocodeTargetReader : apt_complex에서 location IS NULL인 단지 → GeocodeTarget
 *          Processor GeocodeProcessor    : 지번 주소로 좌표 조회, 못 찾으면 도로명 → GeocodedComplex (끝까지 못 찾으면 null로 걸러냄)
 *          Writer    GeocodeWriter       : apt_complex.location UPDATE
 *   afterJob  CollectResultListener : 이번 대상 중 FAILED가 있으면 Job을 FAILED로
 *
 * - @Configuration + @Bean: 메서드가 돌려준 객체를 스프링이 보관(빈 등록)하고, 다른 @Bean 메서드의
 *   파라미터로 넣어 준다. 예) aptTradeDataJob(...)의 prepareTargetsStep 파라미터
 *   = 아래 prepareTargetsStep() 메서드가 만든 Step.
 * - JobRepository: Job·Step 실행 기록을 batch_* 메타 테이블(Flyway V2)에 남기는 저장소. Boot가 자동으로 만든다.
 *   이 기록 덕분에 "같은 runDate로 성공한 Job은 다시 실행되지 않음"과 "실패한 Job의 재시작"이 가능하다.
 * - @EnableBatchProcessing은 붙이지 않는다. 붙이면 Boot의 배치 자동 설정(자동 실행 등)이 꺼진다.
 */
@Configuration
public class JobConfig {

    /**
     * Job = 배치 실행의 가장 큰 단위. Step들을 순서대로 실행한다.
     * - Job 이름("aptTradeDataJob") + 식별 파라미터(runDate) 조합이 하나의 JobInstance가 된다.
     *   같은 조합으로 이미 COMPLETED면 JobInstanceAlreadyCompleteException으로 실행이 막힌다(중복 수집 방지).
     *   같은 조합이 FAILED였다면 "재시작"이 되어 완료된 Step은 건너뛴다.
     * - start → next: 앞 Step이 실패하면 다음 Step은 실행되지 않고 Job이 FAILED로 끝난다.
     * - incrementer(RunIdIncrementer)는 쓰지 않는다. 쓰면 실행마다 새 파라미터가 붙어
     *   위의 중복 실행 차단이 사라진다.
     * - listener(collectResultListener): Job이 끝난 직후 afterJob()이 호출된다. 일부 달이 FAILED면
     *   Step이 전부 COMPLETED여도 Job을 FAILED로 바꿔 종료 코드가 0이 아니게 한다.
     *   collectResultListener 파라미터에는 @Component로 등록된 CollectResultListener 객체가 들어온다.
     */
    @Bean
    public Job aptTradeDataJob(
            JobRepository jobRepository,
            Step prepareTargetsStep,
            Step collectStep,
            Step geocodeStep,
            CollectResultListener collectResultListener) {
        return new JobBuilder("aptTradeDataJob", jobRepository)
                .start(prepareTargetsStep)
                .next(collectStep)
                .next(geocodeStep)
                .listener(collectResultListener)
                .build();
    }

    /**
     * Step 1. Tasklet 방식 Step: execute()를 한 번 호출하고 끝나는 단순한 작업에 쓴다.
     * - transactionManager: execute() 전체를 하나의 DB 트랜잭션으로 묶는다.
     *   ingest_status에 3줄을 쓰다가 실패하면 3줄 모두 취소된다.
     */
    @Bean
    public Step prepareTargetsStep(JobRepository jobRepository,
                                   PlatformTransactionManager transactionManager,
                                   PrepareTargetsTasklet prepareTargetsTasklet
    ) {
        return new StepBuilder("prepareTargetsStep", jobRepository)
                .tasklet(prepareTargetsTasklet, transactionManager)
                .build();
    }

    /**
     * Step 2. Chunk 방식 Step: Reader → Processor → Writer를 Reader가 null을 줄 때까지 반복한다.
     *
     * - <CollectTarget, RawSaveResult>: Reader가 내놓는 타입 → Processor가 돌려주는 타입(= Writer가 받는 타입).
     * - chunk(1): item 1개마다 [read → process → write → 커밋]. 대상 하나(지역×월)가 한 트랜잭션이다.
     *     · 202611 처리 중 실패해도 이미 커밋된 202610 데이터는 DB에 남는다.
     *     · Processor와 Writer가 같은 트랜잭션 안에 있다. Writer에서 단지 upsert는 성공했는데
     *       거래 upsert가 실패하면, 단지 upsert도 함께 롤백된다.
     *     · 단, 원본 파일 저장(Processor)은 DB 작업이 아니라서 롤백되지 않고 남는다(의도된 동작).
     * - 실행 결과의 read/write/commit count가 각각 3이면 3개월이 모두 처리됐다는 뜻이다.
     */
    @Bean
    public Step collectStep(JobRepository jobRepository,
                            PlatformTransactionManager transactionManager,
                            ItemReader<CollectTarget> collectTargetReader,
                            FetchRawProcessor fetchRawProcessor,
                            RawKeyWriter rawKeyWriter
    ) {
        return new StepBuilder("collectStep", jobRepository)
                .<CollectTarget, RawSaveResult>chunk(1)
                .transactionManager(transactionManager)
                .reader(collectTargetReader)
                .processor(fetchRawProcessor)
                .writer(rawKeyWriter)
                .build();
    }

    /**
     * Step 2의 Reader. Step 1이 Job 메모장(ExecutionContext)에 넣어 둔 목록을 꺼내 하나씩 내준다.
     *
     * - @StepScope: 이 빈을 앱 시작 때가 아니라 "Step이 실행될 때" 만든다.
     *   그래야 Step 1이 끝난 뒤의 메모장 값을 읽을 수 있다(앱 시작 시점에는 목록이 아직 없다).
     * - #{jobExecutionContext['collectTargets']}: SpEL 표현식. 현재 Job 실행의 메모장에서
     *   "collectTargets" 키의 값을 꺼낸다. 예) ["11680|202610", "11680|202611", "11680|202612"]
     * - 목록을 문자열로 저장하는 이유: Batch 6은 메모장을 DB에 저장했다가 재시작 때 다시 읽는데,
     *   직접 만든 클래스(CollectTarget)는 보안상 역직렬화를 거부한다. 그래서 "지역|월" 문자열로 넣고
     *   여기서 다시 객체로 바꾼다.
     * - ListItemReader: List를 앞에서부터 하나씩 read()로 내주고, 다 내주면 null을 준다 → Step 종료 신호.
     */
    @Bean
    @StepScope
    public ItemReader<CollectTarget> collectTargetReader(
            @Value("#{jobExecutionContext['collectTargets']}") List<String> targets) {

        List<CollectTarget> items = new ArrayList<>();
        for (String target : targets) {
            String[] parts = target.split("\\|");
            items.add(new CollectTarget(parts[0], parts[1] ));
        }

        return new ListItemReader<>(items);
    }

    /**
     * Step 3. 지오코딩 Step: 좌표(location)가 없는 단지에 좌표를 채운다. (결정 51: 같은 Job의 별도 Step)
     *
     * - 왜 collectStep 안에서 하지 않고 Step을 나눴나: 카카오 장애·한도 초과(429)가 거래 수집 실패로 번지지 않게 하려고.
     *   collectStep이 커밋한 거래·단지는 이 Step이 실패해도 그대로 남는다.
     * - 실패한 단지는 location이 NULL로 남고, 다음 실행의 Reader가 다시 읽어 자연히 재시도된다.
     * - <GeocodeTarget, GeocodedComplex>: Reader가 내주는 타입 → Processor가 돌려주는 타입(= Writer가 받는 타입).
     * - chunk(10): 단지 10개마다 [읽기 10번 → 가공 10번 → 쓰기 1번(10개 묶음) → 커밋].
     *     · Processor의 카카오 호출도 이 트랜잭션 안에서 일어난다. chunk를 크게 잡으면 DB 커넥션을 쥔 채
     *       외부 응답을 오래 기다리게 되므로 단지 단위로는 10 정도로 작게 둔다.
     *     · Writer가 실패하면 그 chunk에서 저장한 geocode_cache 행도 함께 롤백된다(다음 실행에서 다시 조회).
     * - 실행 결과 확인(batch_step_execution):
     *     read_count = 읽은 단지 수, filter_count = Processor가 null을 돌려준(좌표 못 찾은) 수,
     *     write_count = 좌표를 저장한 수. 2026-12-30 실행: read 161 / filter 0 / write 161.
     */
    @Bean
    public Step geocodeStep(JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            ItemReader<GeocodeTarget> geocodeTargetReader,
            GeocodeProcessor geocodeProcessor,
            GeocodeWriter geocodeWriter
    ) {
        return new StepBuilder("geocodeStep", jobRepository)
                .<GeocodeTarget, GeocodedComplex>chunk(10)
                .transactionManager(transactionManager)
                .reader(geocodeTargetReader)
                .processor(geocodeProcessor)
                .writer(geocodeWriter)
                .build();
    }

    /**
     * Step 3의 Reader. 좌표가 없는 단지를 DB에서 한 번에 읽어 List에 담고, 하나씩 내준다.
     *
     * - 읽는 것: 단지 번호 + 주소 조립에 필요한 값. 시도·시군구 이름은 apt_complex에 없어서 region과 JOIN한다.
     *   예) 11680-218 | 서울특별시 | 강남구 | 대치동 316 | 삼성로 212
     * - WHERE location IS NULL: SQL에서 NULL은 "= NULL"로 비교하면 항상 거짓이라 IS NULL을 써야 한다.
     *   이 조건 덕분에 한 번 좌표를 채운 단지는 다음 실행부터 읽히지 않는다 → 카카오 호출 자체가 없다.
     * - @StepScope: 앱이 켜질 때가 아니라 이 Step이 시작될 때 SQL을 실행한다.
     *   그래야 바로 앞 collectStep에서 새로 들어온 단지까지 포함된다.
     * - 왜 List로 한 번에 읽나: Writer가 location을 채우면 "location IS NULL" 조건의 결과가 바뀐다.
     *   여러 번 나눠 읽는 방식(페이지 단위)은 정렬 키를 잘못 잡으면 행을 건너뛸 수 있다. 시작할 때 한 번 다 읽으면
     *   그런 문제가 없다. 단지 수가 수만 개로 커지면 JdbcCursorItemReader / JdbcPagingItemReader(keyset)를 검토한다.
     * - jdbcTemplate.query(sql, RowMapper): SQL 결과의 각 행을 람다로 객체 하나씩 바꿔 List로 돌려준다.
     *   rs.getString("컬럼명")에는 자바 필드 이름(sidoName)이 아니라 DB 컬럼 이름(sido_name)을 넣는다.
     */
    @Bean
    @StepScope
    public ItemReader<GeocodeTarget> geocodeTargetReader(JdbcTemplate jdbcTemplate) {
        String sql = """
                SELECT c.apt_seq, r.sido_name, r.sgg_name, c.jibun_address, c.road_address
                FROM apt_complex c
                JOIN region r ON c.sgg_code = r.sgg_code
                WHERE c.location IS NULL
                ORDER BY c.apt_seq
                """;

        List<GeocodeTarget> items = jdbcTemplate.query(sql, (rs,rowNum) -> new GeocodeTarget(
                rs.getString("apt_seq"),
                rs.getString("sido_Name"),
                rs.getString("sgg_name"),
                rs.getString("jibun_address"),
                rs.getString("road_address")
        ));

        return new ListItemReader<>(items);
    }
}

package com.hy.estate.batch.job;

import com.hy.estate.batch.config.CollectProperties;
import com.hy.estate.region.Region;
import com.hy.estate.region.RegionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.step.StepContribution;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * [흐름 Step 1] 이번 실행에서 수집할 (지역, 월) 목록을 만든다.
 *
 * 예) runDate=2026-12-24, collect.target-months=3, 활성 지역=강남구(11680)
 *   → 대상 월: 202610, 202611, 202612
 *   → ingest_status에 (11680,202610) (11680,202611) (11680,202612)를 PENDING으로 upsert
 *   → Job 메모장 "collectTargets" = ["11680|202610", "11680|202611", "11680|202612"]
 *   → 다음 Step(collectStep)의 Reader가 이 목록을 읽는다.
 *
 * - Tasklet: execute() 한 번으로 끝나는 작업용 인터페이스.
 * - @RequiredArgsConstructor(Lombok): final 필드 3개를 받는 생성자를 자동으로 만든다 → 스프링이 그 생성자로 주입.
 * - 최근 3개월을 매일 다시 받는 이유: 실거래 신고는 계약 후 30일 안에 하면 되고,
 *   해제·등기도 나중에 반영되기 때문이다. 지난달 데이터도 계속 바뀐다.
 */
@Component
@RequiredArgsConstructor
public class PrepareTargetsTasklet implements Tasklet {

    /**
     * ingest_status upsert. ? 자리에는 jdbcTemplate.update(SQL, 값1, 값2)의 값들이 순서대로 들어간다.
     * - 처음 보는 (지역, 월)이면 INSERT ... 'PENDING'.
     * - 이미 있으면(ON CONFLICT: PK가 (sgg_code, deal_ym)) 상태를 다시 PENDING으로 바꾸고 지난 에러를 지운다.
     */
    private static final String UPSERT_SQL = """
                INSERT INTO ingest_status (sgg_code, deal_ym, status)
                VALUES (?, ?, 'PENDING')
                ON CONFLICT (sgg_code, deal_ym)
                DO UPDATE SET status = 'PENDING', last_error = NULL
                """;

    private final RegionRepository regionRepository;
    private final JdbcTemplate jdbcTemplate;
    private final CollectProperties collectProperties;

    /**
     * Step 1의 본체. 스프링 배치가 한 번 호출한다.
     *
     * @param contribution Step 실행 통계(read/write count 등)를 기록하는 객체. 여기서는 쓰지 않는다.
     * @param chunkContext 현재 Step·Job 실행 정보로 들어가는 입구. runDate 파라미터와 Job 메모장을 여기서 꺼낸다.
     * @return RepeatStatus.FINISHED = "한 번으로 끝났다". CONTINUABLE을 돌려주면 execute()가 다시 호출된다.
     */
    @Override
    public RepeatStatus execute(StepContribution contribution, ChunkContext chunkContext) throws Exception {

        //RunDate
        // 명령줄 --args='runDate=2026-12-24'로 넘긴 Job 파라미터를 꺼낸다.
        String runDate = chunkContext.getStepContext()
                .getJobParameters()
                .get("runDate")
                .toString();

        //YearMonth
        LocalDate runLocalDate = LocalDate.parse(runDate);
        YearMonth runMonth = YearMonth.from(runLocalDate);
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMM");
        List<String> targetMonths = new ArrayList<>();

        // i = 2, 1, 0 순서로 runMonth에서 i개월을 뺀다 → 오래된 달부터 [202610, 202611, 202612].
        // YearMonth.minusMonths가 연도 경계를 알아서 처리한다(2027-01에서 2개월 전 = 2026-11).
        for(int i = collectProperties.targetMonths()-1; i>=0; i--) {
            YearMonth month = runMonth.minusMonths(i);
            targetMonths.add(month.format(formatter));
        }

        //활성지역조회
        // core 모듈의 JPA 리포지토리로 region 테이블에서 is_active = true인 지역을 읽는다(지금은 강남구 하나).
        List<Region> activeRegions = regionRepository.findByIsActiveTrue();

        ArrayList<String> collectTargets = new ArrayList<>();
        //지역 x 월마다 Update
        for (Region region: activeRegions) {
            for (String month: targetMonths) {
                jdbcTemplate.update(UPSERT_SQL,region.getSggCode(), month);
                collectTargets.add(region.getSggCode() + "|" + month);
            }
        }

        // Step 메모장이 아니라 "Job" 메모장에 넣는다. Step 메모장은 그 Step 안에서만 보이고,
        // Job 메모장은 다음 Step(collectStep)에서도 읽을 수 있다.
        // Job 메모장은 batch_job_execution_context 테이블에 저장되므로, 재시작 때 이 Step을 건너뛰어도 목록이 복원된다.
        chunkContext.getStepContext()
                .getStepExecution()
                .getJobExecution()
                .getExecutionContext()
                .put("collectTargets", collectTargets);

        return RepeatStatus.FINISHED;
    }
}

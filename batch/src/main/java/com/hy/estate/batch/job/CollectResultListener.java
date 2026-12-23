package com.hy.estate.batch.job;

import lombok.RequiredArgsConstructor;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.listener.JobExecutionListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * [흐름 Job 종료 직후] 이번 실행에서 실패한 달이 하나라도 있으면 Job을 FAILED로 바꾼다.
 *
 *   Job 시작 → Step 1 → Step 2 → [afterJob] → BatchApplication의 System.exit(종료 코드)
 *
 * 왜 필요한가: Processor가 실패를 결과로 돌려주게 바꾼 뒤로는, 3개월이 모두 FAILED여도 Step은 COMPLETED라
 * Job도 COMPLETED(종료 코드 0)로 끝난다. 그러면 2단계의 ECS/EventBridge가 실패를 알 수 없다.
 *
 * 예) 잘못된 키로 실행(runDate=2026-12-28)
 *   → ingest_status 3개월 모두 FAILED
 *   → afterJob이 Job을 FAILED로, exit_message = "수집 실패 :[11680|202610, 11680|202611, 11680|202612]"
 *   → 종료 코드 5 (BatchStatus 목록에서 FAILED의 순서 번호. COMPLETED는 0)
 *
 * - JobExecutionListener: Job 시작 직전(beforeJob)과 끝난 직후(afterJob)에 스프링 배치가 불러 주는 콜백.
 *   JobConfig의 JobBuilder.listener(...)로 등록한다.
 * - 한계: Job만 FAILED이고 Step들은 COMPLETED라, 같은 runDate로 다시 실행하면 완료된 Step을 건너뛰어
 *   재수집하지 않는다. 다음 날 실행(새 runDate)이 최근 3개월을 다시 받으면서 재시도된다.
 */
@Component
@RequiredArgsConstructor
public class CollectResultListener implements JobExecutionListener {

    /** 대상 1개의 현재 상태 조회. 결과가 한 행 한 컬럼이라 queryForObject로 String 하나를 받는다. */
    private static final String STATUS_SQL = """
            SELECT status 
            FROM ingest_status
            WHERE sgg_code = ? AND deal_ym = ?
            """;
    private final JdbcTemplate jdbcTemplate;

    /**
     * @param jobExecution 이번 Job 실행 한 번의 정보(상태, 파라미터, Job 메모장). 스프링 배치가 넘겨준다.
     *                     여기서 setStatus/setExitStatus로 바꾼 값이 batch_job_execution과 종료 코드에 반영된다.
     */
    @Override
    public void afterJob(JobExecution jobExecution) {
        // Step 1(PrepareTargetsTasklet)이 Job 메모장에 넣어 둔 대상 목록. Reader가 읽던 것과 같은 목록이다.
        // 메모장은 Object로 돌려주므로 List<String>으로 형변환한다(이 때문에 unchecked 경고가 난다).
        List<String> targets = (List<String>) jobExecution.getExecutionContext().get("collectTargets");
        // Step 1부터 실패했으면 목록이 없다. 그 경우 Job은 이미 FAILED라 여기서 할 일이 없다.
        if(targets == null) return;

        // 이번 실행 대상만 본다(범위 밖의 오래된 FAILED 행 때문에 Job이 실패하지 않도록).
        List<String> failed = new ArrayList<>();
        for (String target: targets) {
            String[] parts = target.split("\\|");
            String status = jdbcTemplate.queryForObject(STATUS_SQL,String.class, parts[0], parts[1]);
            if("FAILED".equals(status)) failed.add(target);
        }
        // BatchStatus: Job의 상태 → Boot가 종료 코드로 바꾼다.
        // ExitStatus: batch_job_execution.exit_code/exit_message에 남는 값. 어떤 달이 실패했는지 DB에서 바로 보인다.
        if(!failed.isEmpty()) {
            jobExecution.setStatus(BatchStatus.FAILED);
            jobExecution.setExitStatus(ExitStatus.FAILED.addExitDescription("수집 실패 :" + failed));
        }
    }
}

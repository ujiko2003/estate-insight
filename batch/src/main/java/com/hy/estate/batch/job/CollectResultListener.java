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

@Component
@RequiredArgsConstructor
public class CollectResultListener implements JobExecutionListener {

    private static final String STATUS_SQL = """
            SELECT status 
            FROM ingest_status
            WHERE sgg_code = ? AND deal_ym = ?
            """;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void afterJob(JobExecution jobExecution) {
        List<String> targets = (List<String>) jobExecution.getExecutionContext().get("collectTargets");
        if(targets == null) return;

        List<String> failed = new ArrayList<>();
        for (String target: targets) {
            String[] parts = target.split("\\|");
            String status = jdbcTemplate.queryForObject(STATUS_SQL,String.class, parts[0], parts[1]);
            if("FAILED".equals(status)) failed.add(target);
        }
        if(!failed.isEmpty()) {
            jobExecution.setStatus(BatchStatus.FAILED);
            jobExecution.setExitStatus(ExitStatus.FAILED.addExitDescription("수집 실패 :" + failed));
        }
    }
}

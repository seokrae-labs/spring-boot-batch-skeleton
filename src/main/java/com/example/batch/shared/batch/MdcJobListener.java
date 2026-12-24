package com.example.batch.shared.batch;

import org.slf4j.MDC;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.listener.JobExecutionListener;
import org.springframework.core.Ordered;

class MdcJobListener implements JobExecutionListener, Ordered {

    private static final String JOB_NAME = "jobName";
    private static final String JOB_EXECUTION_ID = "jobExecutionId";

    @Override
    public void beforeJob(JobExecution jobExecution) {
        MDC.put(JOB_NAME, jobExecution.getJobInstance().getJobName());
        MDC.put(JOB_EXECUTION_ID, String.valueOf(jobExecution.getId()));
    }

    @Override
    public void afterJob(JobExecution jobExecution) {
        MDC.remove(JOB_NAME);
        MDC.remove(JOB_EXECUTION_ID);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}

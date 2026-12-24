package com.example.batch.shared.batch;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.launch.JobRestartException;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.batch.autoconfigure.JobExecutionEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
class JobExecutionCommandRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(JobExecutionCommandRunner.class);

    private final JobRepository jobRepository;
    private final JobOperator jobOperator;
    private final ApplicationEventPublisher publisher;

    JobExecutionCommandRunner(
            JobRepository jobRepository, JobOperator jobOperator, ApplicationEventPublisher publisher) {
        this.jobRepository = jobRepository;
        this.jobOperator = jobOperator;
        this.publisher = publisher;
    }

    @Override
    public void run(ApplicationArguments args) throws JobRestartException {
        List<String> words = args.getNonOptionArgs();
        if (!JobExecutionCommand.requested(words)) {
            return;
        }
        JobExecutionCommand command = JobExecutionCommand.parse(words);
        JobExecution execution = find(command.executionId());
        switch (command.operation()) {
            case RECOVER -> recover(execution);
            case RESTART -> restart(execution);
        }
    }

    private JobExecution find(long executionId) {
        JobExecution execution = jobRepository.getJobExecution(executionId);
        if (execution == null) {
            throw new IllegalArgumentException("No job execution with id " + executionId);
        }
        return execution;
    }

    private void recover(JobExecution execution) {
        BatchStatus status = execution.getStatus();
        if (!status.isRunning()) {
            throw new IllegalStateException("Cannot recover job execution " + execution.getId()
                    + ": status is " + status + ". recover accepts only STARTING, STARTED or STOPPING");
        }
        jobOperator.recover(execution);
        log.info("Recovered job execution {} of {}: {} -> {}",
                execution.getId(), execution.getJobInstance().getJobName(), status, execution.getStatus());
    }

    private void restart(JobExecution execution) throws JobRestartException {
        JobExecution restarted = jobOperator.restart(execution);
        log.info("Restarted job execution {} as {}: {}",
                execution.getId(), restarted.getId(), restarted.getStatus());
        publisher.publishEvent(new JobExecutionEvent(restarted));
    }
}

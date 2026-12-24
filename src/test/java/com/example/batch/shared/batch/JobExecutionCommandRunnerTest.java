package com.example.batch.shared.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.launch.JobRestartException;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.batch.autoconfigure.JobExecutionEvent;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:command",
    "batch.job-repository.datasource.url=jdbc:h2:mem:command-repository"
})
@RecordApplicationEvents
class JobExecutionCommandRunnerTest {

    private static final AtomicBoolean FAIL = new AtomicBoolean();

    @Autowired
    @Qualifier("jobExecutionCommandRunner")
    private ApplicationRunner runner;

    @Autowired
    private JobOperator jobOperator;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private Job commandTestJob;

    @Autowired
    private ApplicationEvents events;

    @BeforeEach
    void succeed() {
        FAIL.set(false);
    }

    @Test
    void recoversStuckExecutionSoThatItCanBeRestarted() throws Exception {
        JobParameters parameters = parameters();
        JobExecution stuck = stuckExecution(parameters);
        assertThatThrownBy(() -> jobOperator.start(commandTestJob, parameters))
                .isInstanceOf(JobExecutionAlreadyRunningException.class);

        run("recover", stuck.getId());

        JobExecution recovered = find(stuck.getId());
        assertThat(recovered.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(recovered.getStepExecutions())
                .extracting(StepExecution::getStatus)
                .containsExactly(BatchStatus.FAILED);
        assertThat(restartedStatuses()).isEmpty();

        run("restart", stuck.getId());

        assertThat(restartedStatuses()).containsExactly(BatchStatus.COMPLETED);
    }

    @Test
    void recoversRestartedExecutionThatIsStuckAgain() throws Exception {
        FAIL.set(true);
        JobParameters parameters = parameters();
        JobExecution first = stuckExecution(parameters);
        run("recover", first.getId());
        run("restart", first.getId());
        JobExecution second = jobRepository.getLastJobExecution(first.getJobInstance());
        leaveRunning(find(second.getId()));

        run("recover", second.getId());

        assertThat(find(second.getId()).getStatus()).isEqualTo(BatchStatus.FAILED);
    }

    @Test
    void publishesResultOfFailedRestart() throws Exception {
        FAIL.set(true);
        JobExecution failed = jobOperator.start(commandTestJob, parameters());

        run("restart", failed.getId());

        assertThat(restartedStatuses()).containsExactly(BatchStatus.FAILED);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void refusesToRecoverFinishedExecution(boolean failing) throws Exception {
        FAIL.set(failing);
        JobExecution finished = jobOperator.start(commandTestJob, parameters());

        assertThatThrownBy(() -> run("recover", finished.getId()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("status is " + finished.getStatus());
        assertThat(find(finished.getId()).getStatus()).isEqualTo(finished.getStatus());
    }

    @Test
    void refusesToRestartCompletedExecution() throws Exception {
        JobExecution completed = jobOperator.start(commandTestJob, parameters());

        assertThatThrownBy(() -> run("restart", completed.getId()))
                .isInstanceOf(JobRestartException.class)
                .hasMessageContaining("already exists and is complete");
    }

    @Test
    void refusesToRestartStuckExecution() {
        JobExecution stuck = stuckExecution(parameters());

        assertThatThrownBy(() -> run("restart", stuck.getId()))
                .isInstanceOf(JobRestartException.class)
                .hasMessageContaining("already running");
    }

    @ParameterizedTest
    @ValueSource(strings = {"recover", "restart"})
    void rejectsUnknownExecutionId(String operation) {
        assertThatThrownBy(() -> run(operation, 999_999))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No job execution with id 999999");
    }

    @ParameterizedTest
    @ValueSource(strings = {"recover", "recover abc", "restart -1", "restart 1 2", "recover 1 soldDate=2026-04-01"})
    void rejectsMalformedCommand(String line) {
        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments(line.split(" "))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Usage: ");
    }

    private void run(String operation, long executionId) throws Exception {
        runner.run(new DefaultApplicationArguments(operation, String.valueOf(executionId)));
    }

    private JobExecution stuckExecution(JobParameters parameters) {
        try {
            JobExecution execution = jobRepository.createJobExecution(commandTestJob.getName(), parameters);
            jobRepository.createStepExecution("commandTestStep", execution);
            leaveRunning(execution);
            return execution;
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private void leaveRunning(JobExecution execution) {
        for (StepExecution step : execution.getStepExecutions()) {
            step.setStatus(BatchStatus.STARTED);
            step.setEndTime(null);
            jobRepository.update(step);
        }
        execution.setStatus(BatchStatus.STARTED);
        execution.setEndTime(null);
        jobRepository.update(execution);
    }

    private JobExecution find(long executionId) {
        return jobRepository.getJobExecution(executionId);
    }

    private List<BatchStatus> restartedStatuses() {
        return events.stream(JobExecutionEvent.class)
                .map(event -> event.getJobExecution().getStatus())
                .toList();
    }

    private static JobParameters parameters() {
        return new JobParametersBuilder()
                .addString("run", UUID.randomUUID().toString())
                .toJobParameters();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class CommandTestJobConfig {

        @Bean
        Job commandTestJob(JobRepository jobRepository, PlatformTransactionManager transactionManager) {
            return new JobBuilder("commandTestJob", jobRepository)
                    .start(new StepBuilder("commandTestStep", jobRepository)
                            .tasklet((contribution, chunkContext) -> {
                                if (FAIL.get()) {
                                    throw new IllegalStateException("fails on purpose");
                                }
                                return RepeatStatus.FINISHED;
                            })
                            .transactionManager(transactionManager)
                            .build())
                    .build();
        }
    }
}

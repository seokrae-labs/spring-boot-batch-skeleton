package com.example.batch.shared.batch;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:overlap",
    "batch.job-repository.datasource.url=jdbc:h2:mem:overlap-repository"
})
@Import(OverlappingRunGuardTest.OverlapJobs.class)
@Timeout(60)
class OverlappingRunGuardTest {

    private static final CountDownLatch ENTERED = new CountDownLatch(1);
    private static final CountDownLatch RELEASE = new CountDownLatch(1);

    @Autowired
    private Job overlapJob;

    @Autowired
    private JobOperator jobOperator;

    @Test
    void rejectsSameTargetUntilRunningExecutionEnds() throws Exception {
        CompletableFuture<JobExecution> running = CompletableFuture.supplyAsync(() -> run("2026-04-01", "wait"));
        assertThat(ENTERED.await(20, TimeUnit.SECONDS)).isTrue();

        JobExecution overlapping = run("2026-04-01", "2");
        JobExecution anotherTarget = run("2026-04-02", "3");
        RELEASE.countDown();

        assertThat(running.get(20, TimeUnit.SECONDS).getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(overlapping.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(overlapping.getStepExecutions()).isEmpty();
        assertThat(overlapping.getAllFailureExceptions()).singleElement()
                .extracting(Throwable::getMessage).asString()
                .contains("overlapJob with day=2026-04-01 has not ended in job execution ["
                        + running.get().getId() + "]");
        assertThat(anotherTarget.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(run("2026-04-01", "2").getStatus()).isEqualTo(BatchStatus.COMPLETED);
    }

    private JobExecution run(String day, String run) {
        try {
            return jobOperator.start(overlapJob, new JobParametersBuilder()
                    .addString("day", day)
                    .addString("run", run)
                    .toJobParameters());
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class OverlapJobs {

        @Bean
        Job overlapJob(JobRepository jobRepository, PlatformTransactionManager transactionManager) {
            return new JobBuilder("overlapJob", jobRepository)
                    .listener(new OverlappingRunGuard(jobRepository, "day"))
                    .start(new StepBuilder("overlapStep", jobRepository)
                            .tasklet((contribution, chunkContext) -> {
                                if ("wait".equals(chunkContext.getStepContext().getJobParameters().get("run"))) {
                                    ENTERED.countDown();
                                    RELEASE.await();
                                }
                                return RepeatStatus.FINISHED;
                            })
                            .transactionManager(transactionManager)
                            .build())
                    .build();
        }
    }
}

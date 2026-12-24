package com.example.batch.shared.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.batch.BatchApplication;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;

@Timeout(60)
class RunningJobStopperTest {

    private final String jobRepositoryUrl = "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";

    @Test
    void savesStoppedStatusBeforeContextCloses() throws Exception {
        var context = run("30s");
        Probe probe = context.getBean(Probe.class);
        CompletableFuture<JobExecution> job = start(context, "repeatingJob");
        assertThat(probe.entered.await(20, TimeUnit.SECONDS)).isTrue();

        context.close();

        assertThat(savedStatuses("batch_job_execution")).isEqualTo("STOPPED");
        assertThat(savedStatuses("batch_step_execution")).isEqualTo("STOPPED");
        job.get(10, TimeUnit.SECONDS);
    }

    @Test
    void closesContextWhenJobDoesNotStopWithinLimit() throws Exception {
        var context = run("300ms");
        Probe probe = context.getBean(Probe.class);
        CompletableFuture<JobExecution> job = start(context, "blockedJob");
        assertThat(probe.entered.await(20, TimeUnit.SECONDS)).isTrue();

        long began = System.nanoTime();
        context.close();

        assertThat(Duration.ofNanos(System.nanoTime() - began)).isLessThan(Duration.ofSeconds(10));
        assertThat(savedStatuses("batch_job_execution")).isEqualTo("STARTED");
        probe.release.countDown();
        assertThat(job.handle((execution, failure) -> true).get(10, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void waitsForCallThatHasNotReachedTheJob() throws Exception {
        RunningJobStopper stopper = new RunningJobStopper();
        JobOperator delegate = mock(JobOperator.class);
        Probe probe = new Probe();
        when(delegate.start(any(Job.class), any(JobParameters.class))).thenAnswer(invocation -> {
            probe.entered.countDown();
            probe.release.await();
            return null;
        });
        start(stopper.track(delegate), mock(Job.class));
        assertThat(probe.entered.await(10, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Void> stop = CompletableFuture.runAsync(stopper::stop);

        assertThatThrownBy(() -> stop.get(300, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
        probe.release.countDown();
        stop.get(10, TimeUnit.SECONDS);
    }

    @Test
    void rejectsJobAfterShutdownBegins() {
        RunningJobStopper stopper = new RunningJobStopper();
        JobOperator delegate = mock(JobOperator.class);
        JobOperator tracked = stopper.track(delegate);

        stopper.stop();

        assertThatThrownBy(() -> tracked.start(mock(Job.class), new JobParameters()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The application is shutting down");
        verifyNoInteractions(delegate);
    }

    private ConfigurableApplicationContext run(String limit) {
        return new SpringApplicationBuilder(BatchApplication.class, StopProbeJobs.class).run(
                "--spring.datasource.url=jdbc:h2:mem:" + UUID.randomUUID(),
                "--batch.job-repository.datasource.url=" + jobRepositoryUrl,
                "--spring.lifecycle.timeout-per-shutdown-phase=" + limit);
    }

    private static CompletableFuture<JobExecution> start(ConfigurableApplicationContext context, String jobName) {
        return start(context.getBean(JobOperator.class), context.getBean(jobName, Job.class));
    }

    private static CompletableFuture<JobExecution> start(JobOperator jobOperator, Job job) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return jobOperator.start(job, new JobParameters());
            } catch (Exception exception) {
                throw new IllegalStateException(exception);
            }
        });
    }

    private String savedStatuses(String table) {
        return JdbcClient.create(new DriverManagerDataSource(jobRepositoryUrl, "sa", ""))
                .sql("select status from " + table)
                .query(String.class)
                .single();
    }

    static class Probe {

        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class StopProbeJobs {

        @Bean
        Probe stopProbe() {
            return new Probe();
        }

        @Bean
        Job repeatingJob(JobRepository jobRepository, PlatformTransactionManager transactionManager, Probe stopProbe) {
            return new JobBuilder("repeatingJob", jobRepository)
                    .start(new StepBuilder("repeatingStep", jobRepository)
                            .tasklet((contribution, chunkContext) -> {
                                stopProbe.entered.countDown();
                                Thread.sleep(10);
                                return RepeatStatus.CONTINUABLE;
                            })
                            .transactionManager(transactionManager)
                            .build())
                    .build();
        }

        @Bean
        Job blockedJob(JobRepository jobRepository, PlatformTransactionManager transactionManager, Probe stopProbe) {
            return new JobBuilder("blockedJob", jobRepository)
                    .start(new StepBuilder("blockedStep", jobRepository)
                            .tasklet((contribution, chunkContext) -> {
                                stopProbe.entered.countDown();
                                stopProbe.release.await();
                                return RepeatStatus.FINISHED;
                            })
                            .transactionManager(transactionManager)
                            .build())
                    .build();
        }
    }
}

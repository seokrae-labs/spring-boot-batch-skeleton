package com.example.batch.shared.batch;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.listener.JobExecutionListener;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:mdc-job",
    "batch.job-repository.datasource.url=jdbc:h2:mem:mdc-job-repository"
})
@Import(MdcJobListenerTest.ProbeJobs.class)
@ExtendWith(OutputCaptureExtension.class)
class MdcJobListenerTest {

    private static final Map<String, String> SEEN = new LinkedHashMap<>();

    @Autowired
    private JobOperator jobOperator;

    @Autowired
    private Map<String, Job> jobs;

    @BeforeEach
    void clearSeen() {
        SEEN.clear();
    }

    @ParameterizedTest
    @CsvSource({"completingJob, COMPLETED", "failingJob, FAILED"})
    void identifiesEveryJobWhileItRunsAndClearsAfterwards(String jobName, BatchStatus status) throws Exception {
        JobExecution execution = run(jobName);

        assertThat(execution.getStatus()).isEqualTo(status);
        String expected = jobName + " " + execution.getId();
        assertThat(SEEN).containsExactly(
                Map.entry("beforeJob", expected), Map.entry("step", expected), Map.entry("afterJob", expected));
        assertThat(MDC.get("jobName")).isNull();
        assertThat(MDC.get("jobExecutionId")).isNull();
    }

    @Test
    void printsJobNameAndExecutionIdInLogLines(CapturedOutput output) throws Exception {
        JobExecution execution = run("completingJob");
        LoggerFactory.getLogger(MdcJobListenerTest.class).info("after the job");

        assertThat(output.getOut().lines())
                .anyMatch(line -> line.contains("[completingJob " + execution.getId() + "]")
                        && line.contains("Executing step: [completingJobStep]"))
                .anyMatch(line -> line.contains("[- -]") && line.endsWith("after the job"));
    }

    private JobExecution run(String jobName) throws Exception {
        return jobOperator.start(jobs.get(jobName), new JobParametersBuilder()
                .addString("run", UUID.randomUUID().toString())
                .toJobParameters());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeJobs {

        @Bean
        Job completingJob(JobRepository jobRepository, PlatformTransactionManager transactionManager) {
            return probeJob("completingJob", jobRepository, transactionManager, false);
        }

        @Bean
        Job failingJob(JobRepository jobRepository, PlatformTransactionManager transactionManager) {
            return probeJob("failingJob", jobRepository, transactionManager, true);
        }

        private static Job probeJob(
                String name,
                JobRepository jobRepository,
                PlatformTransactionManager transactionManager,
                boolean fails) {
            var step = new StepBuilder(name + "Step", jobRepository)
                    .tasklet((contribution, chunkContext) -> {
                        record("step");
                        if (fails) {
                            throw new IllegalStateException("probe failure");
                        }
                        return RepeatStatus.FINISHED;
                    })
                    .transactionManager(transactionManager)
                    .build();
            return new JobBuilder(name, jobRepository)
                    .listener(new JobExecutionListener() {
                        @Override
                        public void beforeJob(JobExecution jobExecution) {
                            record("beforeJob");
                        }

                        @Override
                        public void afterJob(JobExecution jobExecution) {
                            record("afterJob");
                        }
                    })
                    .start(step)
                    .build();
        }

        private static void record(String point) {
            SEEN.put(point, MDC.get("jobName") + " " + MDC.get("jobExecutionId"));
        }
    }
}

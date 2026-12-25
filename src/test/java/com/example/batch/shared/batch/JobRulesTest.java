package com.example.batch.shared.batch;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.database.JdbcCursorItemReader;
import org.springframework.batch.infrastructure.item.database.builder.JdbcCursorItemReaderBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.context.support.GenericApplicationContext;

class JobRulesTest {

    private static final JavaClasses NOTHING = new ClassFileImporter().importClasses();
    private static final JavaClasses GOOD = new ClassFileImporter().importClasses(GoodConfig.class);
    private static final JavaClasses BAD = new ClassFileImporter().importClasses(BadConfig.class);

    @Test
    void acceptsApplicationWithoutJobs() {
        try (var context = new GenericApplicationContext()) {
            context.refresh();
            assertThatCode(() -> JobRules.assertStepsRunAgainOnRestart(context, Set.of())).doesNotThrowAnyException();
        }
        assertThatCode(() -> JobRules.assertJobsRejectOverlappingRuns(NOTHING, Set.of())).doesNotThrowAnyException();
        assertThatCode(() -> JobRules.assertReadersStartOverAndFetchInBatches(NOTHING, Set.of()))
                .doesNotThrowAnyException();
    }

    @Test
    void acceptsJobsAndReadersThatFollowRules() {
        assertThatCode(() -> JobRules.assertJobsRejectOverlappingRuns(GOOD, Set.of())).doesNotThrowAnyException();
        assertThatCode(() -> JobRules.assertReadersStartOverAndFetchInBatches(GOOD, Set.of()))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsStepsSkippedOnRestart() {
        try (var context = contextWithSteps()) {
            assertThatThrownBy(() -> JobRules.assertStepsRunAgainOnRestart(context, Set.of()))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("job.once is skipped on restart")
                    .hasMessageContaining("loose is skipped on restart")
                    .hasMessageNotContaining("job.again")
                    .hasMessageContaining(".allowStartIfComplete(true)");
        }
    }

    @Test
    void rejectsJobWithoutOverlappingRunGuard() {
        assertThatThrownBy(() -> JobRules.assertJobsRejectOverlappingRuns(BAD, Set.of()))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadConfig.job builds a job without OverlappingRunGuard");
    }

    @Test
    void rejectsReaderWithoutSaveStateOrFetchSize() {
        assertThatThrownBy(() -> JobRules.assertReadersStartOverAndFetchInBatches(BAD, Set.of()))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadConfig.readerWithoutFetchSize builds a reader without .fetchSize(...)")
                .hasMessageContaining("BadConfig.readerWithoutSaveState builds a reader without .saveState(...)")
                .hasMessageNotContaining("BadConfig.readerWithoutFetchSize builds a reader without .saveState(...)")
                .hasMessageNotContaining("BadConfig.readerWithoutSaveState builds a reader without .fetchSize(...)");
    }

    @Test
    void skipsExemptStepsAndMethods() {
        try (var context = contextWithSteps()) {
            assertThatCode(() -> JobRules.assertStepsRunAgainOnRestart(context, Set.of("once", "loose")))
                    .doesNotThrowAnyException();
        }
        assertThatCode(() -> JobRules.assertJobsRejectOverlappingRuns(BAD, Set.of("BadConfig.job")))
                .doesNotThrowAnyException();
        assertThatCode(() -> JobRules.assertReadersStartOverAndFetchInBatches(
                BAD, Set.of("BadConfig.readerWithoutFetchSize", "BadConfig.readerWithoutSaveState")))
                .doesNotThrowAnyException();
    }

    private static GenericApplicationContext contextWithSteps() {
        JobRepository jobRepository = mock(JobRepository.class);
        Job job = new JobBuilder("job", jobRepository)
                .start(step("once", jobRepository, false))
                .next(step("again", jobRepository, true))
                .build();
        var context = new GenericApplicationContext();
        context.registerBean("job", Job.class, () -> job);
        context.registerBean("loose", Step.class, () -> step("loose", jobRepository, false));
        context.refresh();
        return context;
    }

    private static Step step(String name, JobRepository jobRepository, boolean allowStartIfComplete) {
        return new StepBuilder(name, jobRepository)
                .tasklet((contribution, chunkContext) -> RepeatStatus.FINISHED)
                .allowStartIfComplete(allowStartIfComplete)
                .build();
    }

    static class GoodConfig {

        Job job(JobRepository jobRepository, Step step) {
            return new JobBuilder("good", jobRepository)
                    .listener(new OverlappingRunGuard(jobRepository, "day"))
                    .start(step)
                    .build();
        }

        JdbcCursorItemReader<String> reader() {
            return new JdbcCursorItemReaderBuilder<String>().fetchSize(1000).saveState(false).build();
        }
    }

    static class BadConfig {

        Job job(JobRepository jobRepository, Step step) {
            return new JobBuilder("bad", jobRepository).start(step).build();
        }

        JdbcCursorItemReader<String> readerWithoutFetchSize() {
            return new JdbcCursorItemReaderBuilder<String>().saveState(false).build();
        }

        JdbcCursorItemReader<String> readerWithoutSaveState() {
            return new JdbcCursorItemReaderBuilder<String>().fetchSize(1000).build();
        }
    }
}

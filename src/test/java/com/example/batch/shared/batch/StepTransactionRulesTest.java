package com.example.batch.shared.batch;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.support.ListItemReader;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

class StepTransactionRulesTest {

    private final JobRepository jobRepository = mock(JobRepository.class);
    private final PlatformTransactionManager business = new JdbcTransactionManager();

    @Test
    void acceptsStepsThatUseBusinessTransactionManager() {
        try (var context = context(job(tasklet("tasklet", business), chunk("chunk", business)))) {
            assertThatCode(() -> StepTransactionRules.assertStepsUseTransactionManager(context, business, Set.of()))
                    .doesNotThrowAnyException();
        }
    }

    @Test
    void rejectsTaskletAndChunkStepsWithoutTransactionManager() {
        try (var context = context(job(tasklet("tasklet", null), chunk("chunk", null)))) {
            assertThatThrownBy(
                    () -> StepTransactionRules.assertStepsUseTransactionManager(context, business, Set.of()))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("job.tasklet uses ResourcelessTransactionManager")
                    .hasMessageContaining("job.chunk uses ResourcelessTransactionManager");
        }
    }

    @Test
    void rejectsStepWithAnotherTransactionManager() {
        try (var context = context(job(tasklet("tasklet", new JdbcTransactionManager())))) {
            assertThatThrownBy(
                    () -> StepTransactionRules.assertStepsUseTransactionManager(context, business, Set.of()))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("job.tasklet uses JdbcTransactionManager");
        }
    }

    @Test
    void rejectsStepBeanOutsideAnyJob() {
        try (var context = context(tasklet("loose", null))) {
            assertThatThrownBy(
                    () -> StepTransactionRules.assertStepsUseTransactionManager(context, business, Set.of()))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("loose uses ResourcelessTransactionManager");
        }
    }

    @Test
    void skipsExemptStep() {
        try (var context = context(job(tasklet("tasklet", null)))) {
            assertThatCode(() -> StepTransactionRules.assertStepsUseTransactionManager(
                    context, business, Set.of("tasklet")))
                    .doesNotThrowAnyException();
        }
    }

    private Step tasklet(String name, PlatformTransactionManager transactionManager) {
        var builder = new StepBuilder(name, jobRepository)
                .tasklet((contribution, chunkContext) -> RepeatStatus.FINISHED);
        if (transactionManager != null) {
            builder.transactionManager(transactionManager);
        }
        return builder.build();
    }

    private Step chunk(String name, PlatformTransactionManager transactionManager) {
        var builder = new StepBuilder(name, jobRepository)
                .<String, String>chunk(1)
                .reader(new ListItemReader<>(java.util.List.of()))
                .writer(items -> { });
        if (transactionManager != null) {
            builder.transactionManager(transactionManager);
        }
        return builder.build();
    }

    private Job job(Step first, Step... rest) {
        var builder = new JobBuilder("job", jobRepository).start(first);
        for (Step step : rest) {
            builder.next(step);
        }
        return builder.build();
    }

    private static GenericApplicationContext context(Object bean) {
        var context = new GenericApplicationContext();
        if (bean instanceof Job job) {
            context.registerBean("job", Job.class, () -> job);
        } else {
            context.registerBean("step", Step.class, () -> (Step) bean);
        }
        context.refresh();
        return context;
    }
}

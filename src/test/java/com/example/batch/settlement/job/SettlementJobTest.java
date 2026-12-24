package com.example.batch.settlement.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;

import com.example.batch.settlement.domain.SettlementRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.InvalidJobParametersException;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.step.ListableStepLocator;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.batch.jdbc.autoconfigure.BatchDataSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:settlement-job",
    "batch.job-repository.datasource.url=jdbc:h2:mem:settlement-job-repository",
    "settlement.chunk-size=2",
    "settlement.holidays=2026-04-02"
})
class SettlementJobTest {

    @Autowired
    private Job settlementJob;

    @Autowired
    private JobOperator jobOperator;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    @BatchDataSource
    private DataSource jobRepositoryDataSource;

    @MockitoSpyBean
    private SettlementRepository settlementRepository;

    @BeforeEach
    void prepareData() {
        jdbcClient.sql("delete from settlements").update();
        jdbcClient.sql("delete from transactions").update();
        jdbcClient.sql("delete from merchant_contracts").update();
        jdbcClient.sql("insert into merchant_contracts values ('M001', 0.03, 2)").update();
        for (int number = 1; number <= 5; number++) {
            transaction("T00" + number, "2026-04-01T10:00:00+09:00");
        }
    }

    @Test
    void settlesEveryTransactionOfSoldDate() throws Exception {
        transaction("NEXT", "2026-04-02T10:00:00+09:00");

        JobExecution execution = run(parameters());

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(stepNames(execution)).containsExactly(
                "verifyTransactionsStep", "clearSettlementsStep",
                "settleTransactionsStep", "verifySettlementsStep");
        assertThat(settledIds()).containsExactly("T001", "T002", "T003", "T004", "T005");
        assertThat(jdbcClient.sql("select distinct payout_date from settlements").query(LocalDate.class).list())
                .containsExactly(LocalDate.parse("2026-04-06"));
    }

    @Test
    void requiresSoldDate() {
        assertThatThrownBy(() -> run(new JobParametersBuilder().addString("run", "1").toJobParameters()))
                .isInstanceOf(InvalidJobParametersException.class)
                .hasMessageContaining("soldDate");
    }

    @Test
    void failsWithoutTransactionsBeforeDeletingSettlements() throws Exception {
        run(parameters());
        jdbcClient.sql("delete from transactions").update();

        JobExecution execution = run(parameters());

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(execution.getAllFailureExceptions())
                .anyMatch(e -> e.getMessage().contains("정산할 거래가 없습니다"));
        assertThat(stepNames(execution)).containsExactly("verifyTransactionsStep");
        assertThat(settledIds()).hasSize(5);
    }

    @ParameterizedTest
    @CsvSource({
        "delete from settlements where transaction_id = 'T005', '정산 4건 40000원'",
        "update settlements set amount = amount + 1 where transaction_id = 'T005', '정산 5건 50001원'"
    })
    void failsWhenTotalsDiffer(String corruption, String settlementTotal) throws Exception {
        corruptAfterSaving("T005", corruption);

        JobExecution execution = run(parameters());

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(execution.getAllFailureExceptions())
                .anyMatch(e -> e.getMessage().contains("거래 5건 50000원, " + settlementTotal));
    }

    @Test
    void rollsBackOnlyFailedChunkAndRestartsWithoutGapOrDuplicate() throws Exception {
        conflictingSettlement("T004");
        JobParameters parameters = parameters();

        JobExecution failed = run(parameters);

        assertThat(failed.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(settledIds()).containsExactly("T001", "T002");
        assertThat(step(failed, "settleTransactionsStep"))
                .extracting(StepExecution::getCommitCount, StepExecution::getRollbackCount,
                        StepExecution::getWriteCount)
                .containsExactly(1L, 1L, 2L);

        jdbcClient.sql("delete from settlements where sold_date = '2026-01-01'").update();
        JobExecution restarted = run(parameters);

        assertThat(restarted.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(restarted.getJobInstance().getId()).isEqualTo(failed.getJobInstance().getId());
        assertThat(settledIds()).containsExactly("T001", "T002", "T003", "T004", "T005");
        assertThat(recordedWriteCount(restarted, "clearSettlementsStep")).isEqualTo(2);
    }

    @Test
    void settlesAgainOnRestartAfterSettlingCompleted() throws Exception {
        corruptAfterSaving("T005", "delete from settlements where transaction_id = 'T005'");
        JobParameters parameters = parameters();
        JobExecution failed = run(parameters);
        assertThat(step(failed, "settleTransactionsStep").getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(step(failed, "verifySettlementsStep").getStatus()).isEqualTo(BatchStatus.FAILED);
        Mockito.reset(settlementRepository);

        JobExecution restarted = run(parameters);

        assertThat(restarted.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(restarted.getJobInstance().getId()).isEqualTo(failed.getJobInstance().getId());
        assertThat(settledIds()).containsExactly("T001", "T002", "T003", "T004", "T005");
    }

    @Test
    void checksTransactionsAgainOnRestart() throws Exception {
        conflictingSettlement("T004");
        JobParameters parameters = parameters();
        run(parameters);
        jdbcClient.sql("delete from transactions").update();

        JobExecution restarted = run(parameters);

        assertThat(restarted.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(stepNames(restarted)).containsExactly("verifyTransactionsStep");
        assertThat(settledIds()).containsExactly("T001", "T002");
    }

    @Test
    void recordsDeletedCountWhenSettlingSameDateAgain() throws Exception {
        run(parameters());

        JobExecution again = run(parameters());

        assertThat(again.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(recordedWriteCount(again, "clearSettlementsStep")).isEqualTo(5);
        assertThat(settledIds()).containsExactly("T001", "T002", "T003", "T004", "T005");
    }

    @Test
    void everyStepRunsAgainOnRestart() {
        ListableStepLocator steps = (ListableStepLocator) settlementJob;

        assertThat(steps.getStepNames())
                .isNotEmpty()
                .allSatisfy(name -> assertThat(steps.getStep(name).isAllowStartIfComplete())
                        .as("%s.allowStartIfComplete", name)
                        .isTrue());
    }

    private JobExecution run(JobParameters parameters) throws Exception {
        return jobOperator.start(settlementJob, parameters);
    }

    private static JobParameters parameters() {
        return new JobParametersBuilder()
                .addString("soldDate", "2026-04-01")
                .addString("run", UUID.randomUUID().toString())
                .toJobParameters();
    }

    private void corruptAfterSaving(String transactionId, String sql) {
        doAnswer(invocation -> {
            invocation.callRealMethod();
            jdbcClient.sql(sql).update();
            return null;
        }).when(settlementRepository).saveAll(anyList());
    }

    private void transaction(String transactionId, String transactedAt) {
        jdbcClient.sql("insert into transactions values (?, 'M001', 'APPROVAL', 10000, ?)")
                .params(transactionId, OffsetDateTime.parse(transactedAt))
                .update();
    }

    private void conflictingSettlement(String transactionId) {
        jdbcClient.sql("""
                        insert into settlements values (?, 'M001', 'APPROVAL',
                            timestamp with time zone '2026-01-01 10:00:00+09:00', date '2026-01-01',
                            date '2026-01-05', 10000, ?, 300, 30, 9670)
                        """)
                .params(transactionId, new BigDecimal("0.03"))
                .update();
    }

    private List<String> settledIds() {
        return jdbcClient.sql("select transaction_id from settlements where sold_date = '2026-04-01' order by transaction_id")
                .query(String.class)
                .list();
    }

    private long recordedWriteCount(JobExecution execution, String stepName) {
        return JdbcClient.create(jobRepositoryDataSource)
                .sql("select write_count from batch_step_execution where job_execution_id = ? and step_name = ?")
                .params(execution.getId(), stepName)
                .query(Long.class)
                .single();
    }

    private static List<String> stepNames(JobExecution execution) {
        return execution.getStepExecutions().stream().map(StepExecution::getStepName).toList();
    }

    private static StepExecution step(JobExecution execution, String stepName) {
        return execution.getStepExecutions().stream()
                .filter(step -> step.getStepName().equals(stepName))
                .findFirst()
                .orElseThrow();
    }
}

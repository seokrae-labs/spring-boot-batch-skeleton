package com.example.batch.settlement.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.batch.settlement.domain.TransactionWithContract;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.item.ItemStreamReader;
import org.springframework.batch.test.MetaDataInstanceFactory;
import org.springframework.batch.test.StepScopeTestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@ActiveProfiles("local")
@Testcontainers(disabledWithoutDocker = true)
class SettlementJobPostgresqlTest {

    @Container
    private static final PostgreSQLContainer POSTGRESQL =
            new PostgreSQLContainer("postgres:17").withDatabaseName("business");

    @TempDir
    private static Path reportDir;

    @Autowired
    private Job settlementJob;

    @Autowired
    private JobOperator jobOperator;

    @Autowired
    private ItemStreamReader<TransactionWithContract> transactionReader;

    @Autowired
    private JdbcClient jdbcClient;

    @BeforeAll
    static void createJobRepositoryDatabase() throws Exception {
        assertThat(POSTGRESQL.execInContainer("createdb", "-U", POSTGRESQL.getUsername(), "meta").getExitCode())
                .isZero();
    }

    @DynamicPropertySource
    static void databases(DynamicPropertyRegistry registry) {
        registry.add("settlement.report-dir", () -> reportDir.toString());
        registry.add("spring.datasource.url", POSTGRESQL::getJdbcUrl);
        registry.add("batch.job-repository.datasource.url",
                () -> POSTGRESQL.getJdbcUrl().replace("/business", "/meta"));
        for (String prefix : new String[] {"spring.datasource", "batch.job-repository.datasource"}) {
            registry.add(prefix + ".username", POSTGRESQL::getUsername);
            registry.add(prefix + ".password", POSTGRESQL::getPassword);
        }
    }

    @Test
    void settlesSampleTransactions() throws Exception {
        var execution = jobOperator.start(settlementJob, soldDate("2026-04-01"));

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(jdbcClient.sql("select sum(payout_amount) from settlements where sold_date = date '2026-04-01'")
                .query(Long.class)
                .single()).isEqualTo(58240);
        assertThat(reportDir.resolve("2026-04-01")).isDirectoryContaining("glob:**/M001.json");
    }

    @Test
    void readsTransactionsInBatches() throws Exception {
        jdbcClient.sql("""
                        insert into transactions
                        select 'F' || n, 'M001', 'APPROVAL', 10000, timestamptz '2026-02-01 10:00:00+09:00'
                        from generate_series(1, 5000) n
                        """)
                .update();

        inStepOf("2026-02-01", () -> {
            transactionReader.open(new ExecutionContext());
            assertThat(transactionReader.read()).isNotNull();
            assertThat(disconnectReader()).isEqualTo(1);
            assertThatThrownBy(this::readToEnd).hasStackTraceContaining("connection");
            return null;
        });
    }

    private void readToEnd() throws Exception {
        while (transactionReader.read() != null) {
            Thread.onSpinWait();
        }
    }

    private int disconnectReader() {
        return jdbcClient.sql("""
                        select pg_terminate_backend(pid) from pg_stat_activity
                        where state = 'idle in transaction' and query like '%from transactions t%'
                        """)
                .query(Boolean.class)
                .list()
                .size();
    }

    private static void inStepOf(String soldDate, Callable<Void> action) throws Exception {
        StepScopeTestUtils.doInStepScope(MetaDataInstanceFactory.createStepExecution(soldDate(soldDate)), action);
    }

    private static JobParameters soldDate(String soldDate) {
        return new JobParametersBuilder().addString("soldDate", soldDate).toJobParameters();
    }
}

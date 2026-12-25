package com.example.batch;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.batch.shared.batch.JobRules;
import com.example.batch.shared.batch.StepTransactionRules;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.batch.autoconfigure.BatchTransactionManager;
import org.springframework.boot.batch.jdbc.autoconfigure.BatchDataSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

@SpringBootTest
class BatchApplicationTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackagesOf(BatchApplication.class);

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    @BatchDataSource
    private DataSource jobRepositoryDataSource;

    @Autowired
    @BatchTransactionManager
    private PlatformTransactionManager jobRepositoryTransactionManager;

    @Test
    void injectsBusinessDatabaseWithoutQualifier() {
        assertThat(url(dataSource)).startsWith("jdbc:h2:mem:business");
        assertThat(((JdbcTransactionManager) transactionManager).getDataSource()).isSameAs(dataSource);
    }

    @Test
    void injectsJobRepositoryDatabaseWithBatchQualifiers() {
        assertThat(url(jobRepositoryDataSource)).startsWith("jdbc:h2:mem:job-repository");
        assertThat(((JdbcTransactionManager) jobRepositoryTransactionManager).getDataSource())
                .isSameAs(jobRepositoryDataSource);
    }

    @Test
    void createsJobRepositoryTablesOnlyInJobRepositoryDatabase() {
        assertThat(tables(jobRepositoryDataSource))
                .contains("BATCH_JOB_INSTANCE", "BATCH_JOB_EXECUTION", "BATCH_STEP_EXECUTION")
                .allMatch(table -> table.startsWith("BATCH_"));
        assertThat(tables(dataSource)).noneMatch(table -> table.startsWith("BATCH_"));
    }

    @Test
    void everyStepRunsInBusinessTransaction(@Autowired ApplicationContext context) {
        StepTransactionRules.assertStepsUseTransactionManager(context, transactionManager, Set.of());
    }

    @Test
    void everyStepRunsAgainOnRestart(@Autowired ApplicationContext context) {
        JobRules.assertStepsRunAgainOnRestart(context, Set.of());
    }

    @Test
    void everyJobRejectsOverlappingRuns() {
        JobRules.assertJobsRejectOverlappingRuns(CLASSES, Set.of());
    }

    @Test
    void everyReaderStartsOverAndFetchesInBatches() {
        JobRules.assertReadersStartOverAndFetchInBatches(CLASSES, Set.of());
    }

    private static String url(DataSource source) {
        try (var connection = source.getConnection()) {
            return connection.getMetaData().getURL();
        } catch (SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static List<String> tables(DataSource source) {
        return JdbcClient.create(source)
                .sql("select table_name from information_schema.tables where table_schema = 'PUBLIC'")
                .query(String.class)
                .list();
    }
}

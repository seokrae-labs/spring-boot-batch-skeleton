package com.example.batch.settlement.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.example.batch.settlement.domain.AmountTotal;
import com.example.batch.settlement.domain.BusinessCalendar;
import com.example.batch.settlement.domain.Settlement;
import com.example.batch.settlement.domain.SettlementRepository;
import com.example.batch.settlement.domain.TransactionRepository;
import com.example.batch.settlement.domain.TransactionWithContract;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.item.ItemReader;
import org.springframework.batch.infrastructure.item.ItemStreamReader;
import org.springframework.batch.test.MetaDataInstanceFactory;
import org.springframework.batch.test.StepScopeTestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.PlatformTransactionManager;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:settlement-persistence")
@Import(CountingDataSourceConfig.class)
class SettlementPersistenceTest {

    private static final LocalDate SOLD_DATE = LocalDate.parse("2026-04-01");
    private static final BusinessCalendar CALENDAR = new BusinessCalendar(Set.of());

    @Autowired
    private ItemReader<TransactionWithContract> transactionReader;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private SettlementRepository settlementRepository;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void clearTables() {
        jdbcClient.sql("delete from settlements").update();
        jdbcClient.sql("delete from transactions").update();
        jdbcClient.sql("delete from merchant_contracts").update();
        contract("M001", "0.03", 2);
        contract("M002", "0.034567", 1);
    }

    @Test
    void readsTransactionsOfSoldDateInKoreaTime() throws Exception {
        transaction("BEFORE", "M001", 1000, "2026-03-31T23:59:59.999999+09:00");
        transaction("FIRST", "M001", 1000, "2026-04-01T00:00:00+09:00");
        transaction("LAST", "M001", 1000, "2026-04-01T23:59:59.999999+09:00");
        transaction("AFTER", "M001", 1000, "2026-04-02T00:00:00+09:00");

        assertThat(read(SOLD_DATE))
                .extracting(item -> item.transaction().transactionId())
                .containsExactly("FIRST", "LAST");
        assertThat(transactionRepository.totalBySoldDate(SOLD_DATE)).isEqualTo(new AmountTotal(2, 2000));
    }

    @Test
    void readsEachTransactionWithItsContractInOneQuery() throws Exception {
        transaction("T001", "M001", 10000, "2026-04-01T10:00:00+09:00");
        transaction("T002", "M002", 20000, "2026-04-01T11:00:00+09:00");
        transaction("T003", "M001", -10000, "2026-04-01T12:00:00+09:00");
        CountingDataSourceConfig.STATEMENTS.clear();

        List<TransactionWithContract> items = read(SOLD_DATE);

        assertThat(CountingDataSourceConfig.STATEMENTS).hasSize(1);
        assertThat(items)
                .extracting(item -> item.contract().merchantId(), item -> item.contract().feeRate(),
                        item -> item.contract().payoutBusinessDays())
                .containsExactly(
                        tuple("M001", new BigDecimal("0.03"), 2),
                        tuple("M002", new BigDecimal("0.034567"), 1),
                        tuple("M001", new BigDecimal("0.03"), 2));
    }

    @Test
    void failsOnTransactionWithoutContractInsteadOfSkippingIt() {
        transaction("T001", "M001", 10000, "2026-04-01T10:00:00+09:00");
        transaction("T002", "UNKNOWN", 20000, "2026-04-01T11:00:00+09:00");

        assertThatThrownBy(() -> read(SOLD_DATE))
                .hasStackTraceContaining("거래에 맞는 가맹점 계약이 없습니다: 거래 T002, 가맹점 UNKNOWN");
    }

    @Test
    void doesNotSaveReaderPosition() throws Exception {
        transaction("T001", "M001", 10000, "2026-04-01T10:00:00+09:00");
        ExecutionContext executionContext = new ExecutionContext();

        StepScopeTestUtils.doInStepScope(
                MetaDataInstanceFactory.createStepExecution(soldDate(SOLD_DATE)), () -> {
                    ItemStreamReader<TransactionWithContract> reader = stream();
                    reader.open(executionContext);
                    reader.read();
                    reader.update(executionContext);
                    reader.close();
                    return null;
                });

        assertThat(executionContext.isEmpty()).isTrue();
    }

    @Test
    void opensAndClosesStepScopedReaderInStep(
            @Autowired JobRepository jobRepository,
            @Autowired JobOperator jobOperator,
            @Autowired PlatformTransactionManager transactionManager) throws Exception {
        transaction("T001", "M001", 10000, "2026-04-01T10:00:00+09:00");
        transaction("T002", "M002", 20000, "2026-04-01T11:00:00+09:00");
        List<String> written = new ArrayList<>();
        Step step = new StepBuilder("readerProbeStep", jobRepository)
                .<TransactionWithContract, TransactionWithContract>chunk(1)
                .transactionManager(transactionManager)
                .reader(transactionReader)
                .writer(chunk -> chunk.forEach(item -> written.add(item.transaction().transactionId())))
                .build();

        JobExecution execution = jobOperator.start(
                new JobBuilder("readerProbeJob", jobRepository).start(step).build(),
                new JobParametersBuilder().addString("soldDate", "2026-04-01").toJobParameters());

        assertThat(execution.getAllFailureExceptions()).isEmpty();
        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(written).containsExactly("T001", "T002");
        assertThat(activeConnections()).isZero();
    }

    @Test
    void savesSettlementWithoutLosingValues() throws Exception {
        transaction("T001", "M002", 1_000_000, "2026-04-01T23:59:59.999999+09:00");
        Settlement settlement = settle(read(SOLD_DATE).getFirst());

        settlementRepository.saveAll(List.of(settlement));

        jdbcClient.sql("select * from settlements").query(rs -> {
            assertThat(rs.getString("transaction_id")).isEqualTo("T001");
            assertThat(rs.getString("merchant_id")).isEqualTo("M002");
            assertThat(rs.getString("type")).isEqualTo("APPROVAL");
            assertThat(rs.getObject("transacted_at", OffsetDateTime.class).toInstant())
                    .isEqualTo(Instant.parse("2026-04-01T14:59:59.999999Z"));
            assertThat(rs.getObject("sold_date", LocalDate.class)).isEqualTo(SOLD_DATE);
            assertThat(rs.getObject("payout_date", LocalDate.class)).isEqualTo(LocalDate.parse("2026-04-02"));
            assertThat(rs.getLong("amount")).isEqualTo(1_000_000);
            assertThat(rs.getBigDecimal("fee_rate")).isEqualByComparingTo("0.034567");
            assertThat(rs.getLong("fee")).isEqualTo(34_567);
            assertThat(rs.getLong("vat")).isEqualTo(3_456);
            assertThat(rs.getLong("payout_amount")).isEqualTo(961_977);
        });
    }

    @Test
    void rejectsSecondSettlementOfSameTransaction() throws Exception {
        transaction("T001", "M001", 10000, "2026-04-01T10:00:00+09:00");
        Settlement settlement = settle(read(SOLD_DATE).getFirst());
        settlementRepository.saveAll(List.of(settlement));

        assertThatThrownBy(() -> settlementRepository.saveAll(List.of(settlement)))
                .isInstanceOf(DuplicateKeyException.class);
        assertThat(settlementRepository.totalBySoldDate(SOLD_DATE)).isEqualTo(new AmountTotal(1, 10000));
    }

    @Test
    void deletesOnlySettlementsOfSoldDateAndReturnsCount() throws Exception {
        LocalDate nextDate = SOLD_DATE.plusDays(1);
        transaction("T001", "M001", 10000, "2026-04-01T10:00:00+09:00");
        transaction("T002", "M001", -3000, "2026-04-01T11:00:00+09:00");
        transaction("T003", "M001", 5000, "2026-04-02T10:00:00+09:00");
        settlementRepository.saveAll(read(SOLD_DATE).stream().map(this::settle).toList());
        settlementRepository.saveAll(read(nextDate).stream().map(this::settle).toList());
        assertThat(settlementRepository.totalBySoldDate(SOLD_DATE)).isEqualTo(new AmountTotal(2, 7000));

        assertThat(settlementRepository.deleteBySoldDate(SOLD_DATE)).isEqualTo(2);

        assertThat(settlementRepository.totalBySoldDate(SOLD_DATE)).isEqualTo(new AmountTotal(0, 0));
        assertThat(settlementRepository.totalBySoldDate(nextDate)).isEqualTo(new AmountTotal(1, 5000));
        assertThat(settlementRepository.deleteBySoldDate(SOLD_DATE)).isZero();
    }

    @Test
    void localScriptsCanRunRepeatedlyWithoutChangingExistingRows() throws Exception {
        clearAllRows();
        ResourceDatabasePopulator scripts = new ResourceDatabasePopulator(
                new ClassPathResource("schema.sql"), new ClassPathResource("data.sql"));
        scripts.setSqlScriptEncoding("UTF-8");
        scripts.execute(dataSource);
        jdbcClient.sql("update merchant_contracts set fee_rate = 0.05 where merchant_id = 'M001'").update();

        scripts.execute(dataSource);

        assertThat(count("merchant_contracts")).isEqualTo(2);
        assertThat(count("transactions")).isEqualTo(5);
        assertThat(count("settlements")).isEqualTo(1);
        assertThat(jdbcClient.sql("select fee_rate from merchant_contracts where merchant_id = 'M001'")
                .query(BigDecimal.class).single()).isEqualByComparingTo("0.05");
    }

    @Test
    void exampleSettlementMatchesDomainCalculation() throws Exception {
        clearAllRows();
        new ResourceDatabasePopulator(new ClassPathResource("data.sql")).execute(dataSource);
        LocalDate exampleDate = LocalDate.parse("2026-03-31");
        Settlement expected = settle(read(exampleDate).getFirst());

        jdbcClient.sql("select * from settlements").query(rs -> {
            assertThat(rs.getString("transaction_id")).isEqualTo(expected.transactionId());
            assertThat(rs.getObject("payout_date", LocalDate.class)).isEqualTo(expected.payoutDate());
            assertThat(rs.getBigDecimal("fee_rate")).isEqualByComparingTo(expected.feeRate());
            assertThat(rs.getLong("fee")).isEqualTo(expected.fee());
            assertThat(rs.getLong("vat")).isEqualTo(expected.vat());
            assertThat(rs.getLong("payout_amount")).isEqualTo(expected.payoutAmount());
        });
    }

    private void clearAllRows() {
        jdbcClient.sql("delete from settlements").update();
        jdbcClient.sql("delete from transactions").update();
        jdbcClient.sql("delete from merchant_contracts").update();
    }

    private List<TransactionWithContract> read(LocalDate soldDate) throws Exception {
        return StepScopeTestUtils.doInStepScope(
                MetaDataInstanceFactory.createStepExecution(soldDate(soldDate)), () -> {
                    ItemStreamReader<TransactionWithContract> reader = stream();
                    reader.open(new ExecutionContext());
                    try {
                        List<TransactionWithContract> items = new ArrayList<>();
                        TransactionWithContract item;
                        while ((item = reader.read()) != null) {
                            items.add(item);
                        }
                        return items;
                    } finally {
                        reader.close();
                    }
                });
    }

    private ItemStreamReader<TransactionWithContract> stream() {
        return (ItemStreamReader<TransactionWithContract>) transactionReader;
    }

    private static JobParameters soldDate(LocalDate soldDate) {
        return new JobParametersBuilder().addLocalDate("soldDate", soldDate).toJobParameters();
    }

    private Settlement settle(TransactionWithContract item) {
        return Settlement.of(item.transaction(), item.contract(), CALENDAR);
    }

    private int activeConnections() throws Exception {
        return dataSource.unwrap(com.zaxxer.hikari.HikariDataSource.class)
                .getHikariPoolMXBean()
                .getActiveConnections();
    }

    private long count(String table) {
        return jdbcClient.sql("select count(*) from " + table).query(Long.class).single();
    }

    private void contract(String merchantId, String feeRate, int payoutBusinessDays) {
        jdbcClient.sql("insert into merchant_contracts values (?, ?, ?)")
                .params(merchantId, new BigDecimal(feeRate), payoutBusinessDays)
                .update();
    }

    private void transaction(String transactionId, String merchantId, long amount, String transactedAt) {
        jdbcClient.sql("insert into transactions values (?, ?, ?, ?, ?)")
                .params(transactionId, merchantId, amount > 0 ? "APPROVAL" : "CANCEL", amount,
                        OffsetDateTime.parse(transactedAt))
                .update();
    }
}

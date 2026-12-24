package com.example.batch.settlement.job;

import com.example.batch.settlement.domain.AmountTotal;
import com.example.batch.settlement.domain.BusinessCalendar;
import com.example.batch.settlement.domain.Settlement;
import com.example.batch.settlement.domain.SettlementReport;
import com.example.batch.settlement.domain.SettlementReportStore;
import com.example.batch.settlement.domain.SettlementRepository;
import com.example.batch.settlement.domain.TransactionRepository;
import com.example.batch.settlement.domain.TransactionWithContract;
import com.example.batch.shared.batch.OverlappingRunGuard;
import java.time.LocalDate;
import java.util.List;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.DefaultJobParametersValidator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.infrastructure.item.ItemStreamReader;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SettlementProperties.class)
class SettlementJobConfig {

    private static final String SOLD_DATE = "soldDate";

    @Bean
    Job settlementJob(
            JobRepository jobRepository,
            Step verifyTransactionsStep,
            Step clearSettlementsStep,
            Step settleTransactionsStep,
            Step verifySettlementsStep,
            Step exportReportStep) {
        return new JobBuilder("settlementJob", jobRepository)
                .validator(new DefaultJobParametersValidator(new String[] {SOLD_DATE}, new String[0]))
                .listener(new OverlappingRunGuard(jobRepository, SOLD_DATE))
                .start(verifyTransactionsStep)
                .next(clearSettlementsStep)
                .next(settleTransactionsStep)
                .next(verifySettlementsStep)
                .next(exportReportStep)
                .build();
    }

    @Bean
    Step verifyTransactionsStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            Tasklet verifyTransactionsTasklet) {
        return taskletStep("verifyTransactionsStep", jobRepository, transactionManager, verifyTransactionsTasklet);
    }

    @Bean
    Step clearSettlementsStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            Tasklet clearSettlementsTasklet) {
        return taskletStep("clearSettlementsStep", jobRepository, transactionManager, clearSettlementsTasklet);
    }

    @Bean
    Step settleTransactionsStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            ItemStreamReader<TransactionWithContract> transactionReader,
            SettlementRepository settlementRepository,
            SettlementProperties properties) {
        BusinessCalendar calendar = new BusinessCalendar(properties.holidays());
        return new StepBuilder("settleTransactionsStep", jobRepository)
                .<TransactionWithContract, Settlement>chunk(properties.chunkSize())
                .transactionManager(transactionManager)
                .reader(transactionReader)
                .processor(item -> Settlement.of(item.transaction(), item.contract(), calendar))
                .writer(chunk -> settlementRepository.saveAll(chunk.getItems()))
                .allowStartIfComplete(true)
                .build();
    }

    @Bean
    Step verifySettlementsStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            Tasklet verifySettlementsTasklet) {
        return taskletStep("verifySettlementsStep", jobRepository, transactionManager, verifySettlementsTasklet);
    }

    @Bean
    Step exportReportStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            Tasklet exportReportTasklet) {
        return taskletStep("exportReportStep", jobRepository, transactionManager, exportReportTasklet);
    }

    @Bean
    @StepScope
    Tasklet verifyTransactionsTasklet(
            TransactionRepository transactionRepository,
            @Value("#{jobParameters['soldDate']}") LocalDate soldDate) {
        return (contribution, chunkContext) -> {
            if (transactionRepository.totalBySoldDate(soldDate).count() == 0) {
                throw new IllegalStateException("정산할 거래가 없습니다: 매출일 " + soldDate);
            }
            return RepeatStatus.FINISHED;
        };
    }

    @Bean
    @StepScope
    Tasklet clearSettlementsTasklet(
            SettlementRepository settlementRepository,
            @Value("#{jobParameters['soldDate']}") LocalDate soldDate) {
        return (contribution, chunkContext) -> {
            contribution.incrementWriteCount(settlementRepository.deleteBySoldDate(soldDate));
            return RepeatStatus.FINISHED;
        };
    }

    @Bean
    @StepScope
    Tasklet verifySettlementsTasklet(
            TransactionRepository transactionRepository,
            SettlementRepository settlementRepository,
            @Value("#{jobParameters['soldDate']}") LocalDate soldDate) {
        return (contribution, chunkContext) -> {
            AmountTotal transactions = transactionRepository.totalBySoldDate(soldDate);
            AmountTotal settlements = settlementRepository.totalBySoldDate(soldDate);
            if (!transactions.equals(settlements)) {
                throw new IllegalStateException("거래와 정산의 합계가 다릅니다: 매출일 " + soldDate
                        + ", 거래 " + transactions.count() + "건 " + transactions.amount()
                        + "원, 정산 " + settlements.count() + "건 " + settlements.amount() + "원");
            }
            return RepeatStatus.FINISHED;
        };
    }

    @Bean
    @StepScope
    Tasklet exportReportTasklet(
            SettlementRepository settlementRepository,
            SettlementReportStore reportStore,
            @Value("#{jobParameters['soldDate']}") LocalDate soldDate) {
        return (contribution, chunkContext) -> {
            List<String> merchantIds = settlementRepository.merchantIdsBySoldDate(soldDate);
            reportStore.replace(soldDate, merchantIds.stream()
                    .map(merchantId -> SettlementReport.of(
                            merchantId, soldDate, settlementRepository.linesOf(merchantId, soldDate))));
            contribution.incrementWriteCount(merchantIds.size());
            return RepeatStatus.FINISHED;
        };
    }

    private static Step taskletStep(
            String name,
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            Tasklet tasklet) {
        return new StepBuilder(name, jobRepository)
                .tasklet(tasklet)
                .transactionManager(transactionManager)
                .allowStartIfComplete(true)
                .build();
    }
}

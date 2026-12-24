package com.example.batch.settlement.infrastructure;

import com.example.batch.settlement.domain.MerchantContract;
import com.example.batch.settlement.domain.Transaction;
import com.example.batch.settlement.domain.TransactionType;
import com.example.batch.settlement.domain.TransactionWithContract;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import javax.sql.DataSource;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.infrastructure.item.ItemStreamReader;
import org.springframework.batch.infrastructure.item.database.builder.JdbcCursorItemReaderBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class TransactionReaderConfig {

    private static final int FETCH_SIZE = 1000;

    @Bean
    @StepScope
    ItemStreamReader<TransactionWithContract> transactionReader(
            DataSource dataSource, @Value("#{jobParameters['soldDate']}") LocalDate soldDate) {
        SoldDateRange range = SoldDateRange.of(soldDate);
        return new JdbcCursorItemReaderBuilder<TransactionWithContract>()
                .name("transactionReader")
                .dataSource(dataSource)
                .sql("""
                        select t.transaction_id, t.merchant_id, t.type, t.amount, t.transacted_at,
                               c.merchant_id as contract_merchant_id, c.fee_rate, c.payout_business_days
                        from transactions t
                        left join merchant_contracts c on c.merchant_id = t.merchant_id
                        where t.transacted_at >= ? and t.transacted_at < ?
                        order by t.transaction_id
                        """)
                .queryArguments(range.from(), range.until())
                .rowMapper((rs, rowNumber) -> toTransactionWithContract(rs))
                .fetchSize(FETCH_SIZE)
                .saveState(false)
                .build();
    }

    private static TransactionWithContract toTransactionWithContract(ResultSet rs) throws SQLException {
        Transaction transaction = new Transaction(
                rs.getString("transaction_id"),
                rs.getString("merchant_id"),
                TransactionType.valueOf(rs.getString("type")),
                rs.getLong("amount"),
                rs.getObject("transacted_at", OffsetDateTime.class).toInstant());
        String contractMerchantId = rs.getString("contract_merchant_id");
        if (contractMerchantId == null) {
            throw new IllegalStateException("거래에 맞는 가맹점 계약이 없습니다: 거래 "
                    + transaction.transactionId() + ", 가맹점 " + transaction.merchantId());
        }
        MerchantContract contract = new MerchantContract(
                contractMerchantId,
                rs.getBigDecimal("fee_rate").stripTrailingZeros(),
                rs.getInt("payout_business_days"));
        return new TransactionWithContract(transaction, contract);
    }
}

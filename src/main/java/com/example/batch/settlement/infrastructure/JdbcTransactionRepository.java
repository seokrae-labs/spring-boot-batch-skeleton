package com.example.batch.settlement.infrastructure;

import com.example.batch.settlement.domain.AmountTotal;
import com.example.batch.settlement.domain.TransactionRepository;
import java.time.LocalDate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTransactionRepository implements TransactionRepository {

    private final JdbcClient jdbcClient;

    JdbcTransactionRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public AmountTotal totalBySoldDate(LocalDate soldDate) {
        SoldDateRange range = SoldDateRange.of(soldDate);
        return jdbcClient.sql("""
                        select count(*) as total_count, coalesce(sum(amount), 0) as total_amount
                        from transactions
                        where transacted_at >= ? and transacted_at < ?
                        """)
                .params(range.from(), range.until())
                .query((rs, rowNumber) -> new AmountTotal(rs.getLong("total_count"), rs.getLong("total_amount")))
                .single();
    }
}

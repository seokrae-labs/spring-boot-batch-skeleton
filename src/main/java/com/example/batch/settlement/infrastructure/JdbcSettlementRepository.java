package com.example.batch.settlement.infrastructure;

import com.example.batch.settlement.domain.AmountTotal;
import com.example.batch.settlement.domain.Settlement;
import com.example.batch.settlement.domain.SettlementRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSettlementRepository implements SettlementRepository {

    private final JdbcTemplate jdbcTemplate;

    JdbcSettlementRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void saveAll(List<? extends Settlement> settlements) {
        jdbcTemplate.batchUpdate("""
                        insert into settlements (transaction_id, merchant_id, type, transacted_at, sold_date,
                                                 payout_date, amount, fee_rate, fee, vat, payout_amount)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                settlements.stream().map(JdbcSettlementRepository::toRow).toList());
    }

    @Override
    public int deleteBySoldDate(LocalDate soldDate) {
        return jdbcTemplate.update("delete from settlements where sold_date = ?", soldDate);
    }

    @Override
    public AmountTotal totalBySoldDate(LocalDate soldDate) {
        return jdbcTemplate.queryForObject("""
                        select count(*) as total_count, coalesce(sum(amount), 0) as total_amount
                        from settlements
                        where sold_date = ?
                        """,
                (rs, rowNumber) -> new AmountTotal(rs.getLong("total_count"), rs.getLong("total_amount")),
                soldDate);
    }

    private static Object[] toRow(Settlement settlement) {
        return new Object[] {
            settlement.transactionId(),
            settlement.merchantId(),
            settlement.type().name(),
            settlement.transactedAt().atOffset(ZoneOffset.UTC),
            settlement.soldDate(),
            settlement.payoutDate(),
            settlement.amount(),
            settlement.feeRate(),
            settlement.fee(),
            settlement.vat(),
            settlement.payoutAmount()
        };
    }
}

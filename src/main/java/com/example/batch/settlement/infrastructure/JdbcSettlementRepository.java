package com.example.batch.settlement.infrastructure;

import com.example.batch.settlement.domain.AmountTotal;
import com.example.batch.settlement.domain.Settlement;
import com.example.batch.settlement.domain.SettlementLine;
import com.example.batch.settlement.domain.SettlementRepository;
import com.example.batch.settlement.domain.TransactionType;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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

    @Override
    public List<String> merchantIdsBySoldDate(LocalDate soldDate) {
        return jdbcTemplate.queryForList(
                "select distinct merchant_id from settlements where sold_date = ? order by merchant_id",
                String.class,
                soldDate);
    }

    @Override
    public List<SettlementLine> linesOf(String merchantId, LocalDate soldDate) {
        return jdbcTemplate.query("""
                        select transaction_id, type, transacted_at, payout_date,
                               amount, fee_rate, fee, vat, payout_amount
                        from settlements
                        where sold_date = ? and merchant_id = ?
                        order by transacted_at, transaction_id
                        """,
                (rs, rowNumber) -> new SettlementLine(
                        rs.getString("transaction_id"),
                        TransactionType.valueOf(rs.getString("type")),
                        rs.getObject("transacted_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("payout_date", LocalDate.class),
                        rs.getLong("amount"),
                        rs.getBigDecimal("fee_rate"),
                        rs.getLong("fee"),
                        rs.getLong("vat"),
                        rs.getLong("payout_amount")),
                soldDate,
                merchantId);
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

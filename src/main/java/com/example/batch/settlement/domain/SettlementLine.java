package com.example.batch.settlement.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record SettlementLine(
        String transactionId,
        TransactionType type,
        Instant transactedAt,
        LocalDate payoutDate,
        long amount,
        BigDecimal feeRate,
        long fee,
        long vat,
        long payoutAmount) {
}

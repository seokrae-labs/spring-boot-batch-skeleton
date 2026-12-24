package com.example.batch.settlement.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;

public final class Settlement {

    private static final BigDecimal VAT_RATE = new BigDecimal("0.1");

    private final String transactionId;
    private final String merchantId;
    private final TransactionType type;
    private final Instant transactedAt;
    private final LocalDate soldDate;
    private final LocalDate payoutDate;
    private final long amount;
    private final BigDecimal feeRate;
    private final long fee;
    private final long vat;
    private final long payoutAmount;

    private Settlement(Transaction transaction, MerchantContract contract, BusinessCalendar calendar) {
        this.transactionId = transaction.transactionId();
        this.merchantId = transaction.merchantId();
        this.type = transaction.type();
        this.transactedAt = transaction.transactedAt();
        this.soldDate = transaction.soldDate();
        this.payoutDate = calendar.plusBusinessDays(soldDate, contract.payoutBusinessDays());
        this.amount = transaction.amount();
        this.feeRate = contract.feeRate();
        this.fee = truncatedProduct(amount, feeRate);
        this.vat = truncatedProduct(fee, VAT_RATE);
        this.payoutAmount = amount - fee - vat;
    }

    public static Settlement of(Transaction transaction, MerchantContract contract, BusinessCalendar calendar) {
        if (!transaction.merchantId().equals(contract.merchantId())) {
            throw new IllegalArgumentException("거래와 계약의 가맹점이 다릅니다: 거래 "
                    + transaction.merchantId() + ", 계약 " + contract.merchantId());
        }
        return new Settlement(transaction, contract, calendar);
    }

    private static long truncatedProduct(long base, BigDecimal rate) {
        return BigDecimal.valueOf(base)
                .multiply(rate)
                .setScale(0, RoundingMode.DOWN)
                .longValueExact();
    }

    public String transactionId() {
        return transactionId;
    }

    public String merchantId() {
        return merchantId;
    }

    public TransactionType type() {
        return type;
    }

    public Instant transactedAt() {
        return transactedAt;
    }

    public LocalDate soldDate() {
        return soldDate;
    }

    public LocalDate payoutDate() {
        return payoutDate;
    }

    public long amount() {
        return amount;
    }

    public BigDecimal feeRate() {
        return feeRate;
    }

    public long fee() {
        return fee;
    }

    public long vat() {
        return vat;
    }

    public long payoutAmount() {
        return payoutAmount;
    }
}

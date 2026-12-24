package com.example.batch.settlement.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;

public record Transaction(
        String transactionId,
        String merchantId,
        TransactionType type,
        long amount,
        Instant transactedAt) {

    public static final ZoneId SOLD_DATE_ZONE = ZoneId.of("Asia/Seoul");

    public Transaction {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(merchantId, "merchantId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(transactedAt, "transactedAt");
        boolean signMatchesType = switch (type) {
            case APPROVAL -> amount > 0;
            case CANCEL -> amount < 0;
        };
        if (!signMatchesType) {
            throw new IllegalArgumentException(
                    "승인 금액은 양수, 취소 금액은 음수여야 합니다: " + type + " " + amount);
        }
    }

    public LocalDate soldDate() {
        return LocalDate.ofInstant(transactedAt, SOLD_DATE_ZONE);
    }
}

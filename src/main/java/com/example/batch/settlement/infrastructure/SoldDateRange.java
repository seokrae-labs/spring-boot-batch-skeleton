package com.example.batch.settlement.infrastructure;

import com.example.batch.settlement.domain.Transaction;
import java.time.LocalDate;
import java.time.OffsetDateTime;

record SoldDateRange(OffsetDateTime from, OffsetDateTime until) {

    static SoldDateRange of(LocalDate soldDate) {
        return new SoldDateRange(startOf(soldDate), startOf(soldDate.plusDays(1)));
    }

    private static OffsetDateTime startOf(LocalDate date) {
        return date.atStartOfDay(Transaction.SOLD_DATE_ZONE).toOffsetDateTime();
    }
}

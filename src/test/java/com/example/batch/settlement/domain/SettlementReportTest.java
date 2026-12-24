package com.example.batch.settlement.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class SettlementReportTest {

    private static final LocalDate SOLD_DATE = LocalDate.parse("2026-04-01");

    @Test
    void sumsStoredAmountsByTypeWithoutRecalculating() {
        SettlementReport report = SettlementReport.of("M001", SOLD_DATE, List.of(
                line(TransactionType.APPROVAL, "2026-04-03", 100, 7, 2, 91),
                line(TransactionType.CANCEL, "2026-04-03", -300, -5, -1, -294)));

        assertThat(report.approval()).isEqualTo(new SettlementReport.Totals(1, 100, 7, 2, 91));
        assertThat(report.cancel()).isEqualTo(new SettlementReport.Totals(1, -300, -5, -1, -294));
        assertThat(report.total()).isEqualTo(new SettlementReport.Totals(2, -200, 2, 1, -203));
    }

    @Test
    void requiresSinglePayoutDate() {
        assertThatThrownBy(() -> SettlementReport.of("M001", SOLD_DATE, List.of(
                line(TransactionType.APPROVAL, "2026-04-03", 100, 3, 0, 97),
                line(TransactionType.APPROVAL, "2026-04-06", 100, 3, 0, 97))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("지급일");
    }

    private static SettlementLine line(
            TransactionType type, String payoutDate, long amount, long fee, long vat, long payoutAmount) {
        return new SettlementLine("T001", type, Instant.parse("2026-04-01T01:00:00Z"),
                LocalDate.parse(payoutDate), amount, new BigDecimal("0.03"), fee, vat, payoutAmount);
    }
}

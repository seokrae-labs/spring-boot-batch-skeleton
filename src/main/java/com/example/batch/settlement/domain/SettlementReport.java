package com.example.batch.settlement.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Predicate;

public record SettlementReport(
        String merchantId,
        LocalDate soldDate,
        LocalDate payoutDate,
        Totals approval,
        Totals cancel,
        Totals total,
        List<SettlementLine> details) {

    public record Totals(long count, long amount, long fee, long vat, long payoutAmount) {

        private static final Totals ZERO = new Totals(0, 0, 0, 0, 0);

        private static Totals of(List<SettlementLine> lines, Predicate<SettlementLine> filter) {
            return lines.stream().filter(filter).reduce(ZERO, Totals::plus, Totals::plus);
        }

        private Totals plus(SettlementLine line) {
            return plus(new Totals(1, line.amount(), line.fee(), line.vat(), line.payoutAmount()));
        }

        private Totals plus(Totals other) {
            return new Totals(
                    Math.addExact(count, other.count),
                    Math.addExact(amount, other.amount),
                    Math.addExact(fee, other.fee),
                    Math.addExact(vat, other.vat),
                    Math.addExact(payoutAmount, other.payoutAmount));
        }
    }

    public static SettlementReport of(String merchantId, LocalDate soldDate, List<SettlementLine> lines) {
        List<LocalDate> payoutDates = lines.stream().map(SettlementLine::payoutDate).distinct().toList();
        if (payoutDates.size() != 1) {
            throw new IllegalStateException("리포트의 지급일은 하나여야 합니다: 가맹점 " + merchantId
                    + ", 매출일 " + soldDate + ", 지급일 " + payoutDates);
        }
        return new SettlementReport(
                merchantId,
                soldDate,
                payoutDates.getFirst(),
                Totals.of(lines, line -> line.type() == TransactionType.APPROVAL),
                Totals.of(lines, line -> line.type() == TransactionType.CANCEL),
                Totals.of(lines, line -> true),
                List.copyOf(lines));
    }
}

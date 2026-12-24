package com.example.batch.settlement.infrastructure;

import com.example.batch.settlement.domain.SettlementLine;
import com.example.batch.settlement.domain.SettlementReport;
import com.example.batch.settlement.domain.Transaction;
import com.example.batch.settlement.domain.TransactionType;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

record SettlementReportJson(
        String merchantId,
        LocalDate soldDate,
        LocalDate payoutDate,
        String currency,
        Summary summary,
        List<Detail> details) {

    record Summary(SettlementReport.Totals approval, SettlementReport.Totals cancel, SettlementReport.Totals total) {
    }

    record Detail(
            String transactionId,
            TransactionType type,
            OffsetDateTime transactedAt,
            long amount,
            String feeRate,
            long fee,
            long vat,
            long payoutAmount) {

        private static Detail from(SettlementLine line) {
            return new Detail(
                    line.transactionId(),
                    line.type(),
                    line.transactedAt().atZone(Transaction.SOLD_DATE_ZONE).toOffsetDateTime(),
                    line.amount(),
                    line.feeRate().stripTrailingZeros().toPlainString(),
                    line.fee(),
                    line.vat(),
                    line.payoutAmount());
        }
    }

    static SettlementReportJson from(SettlementReport report) {
        return new SettlementReportJson(
                report.merchantId(),
                report.soldDate(),
                report.payoutDate(),
                "KRW",
                new Summary(report.approval(), report.cancel(), report.total()),
                report.details().stream().map(Detail::from).toList());
    }
}

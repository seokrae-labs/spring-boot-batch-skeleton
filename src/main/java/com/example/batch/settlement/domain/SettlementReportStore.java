package com.example.batch.settlement.domain;

import java.time.LocalDate;
import java.util.stream.Stream;

public interface SettlementReportStore {

    void replace(LocalDate soldDate, Stream<SettlementReport> reports);
}

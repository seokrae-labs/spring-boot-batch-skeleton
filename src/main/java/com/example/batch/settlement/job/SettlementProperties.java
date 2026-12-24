package com.example.batch.settlement.job;

import java.time.LocalDate;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("settlement")
record SettlementProperties(@DefaultValue("100") int chunkSize, @DefaultValue Set<LocalDate> holidays) {
}

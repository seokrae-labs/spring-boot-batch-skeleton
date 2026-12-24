package com.example.batch.settlement.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

import com.example.batch.settlement.domain.SettlementLine;
import com.example.batch.settlement.domain.SettlementReport;
import com.example.batch.settlement.domain.TransactionType;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class JsonSettlementReportStoreTest {

    private static final LocalDate SOLD_DATE = LocalDate.parse("2026-04-01");

    @TempDir
    Path directory;

    @Test
    void writesAmountsAsIntegersRateAsStringAndTimesInSeoulOffset() {
        store().replace(SOLD_DATE, Stream.of(SettlementReport.of("M001", SOLD_DATE, List.of(
                line("T001", TransactionType.APPROVAL, "2026-04-01T01:00:00Z", 10000, 300, 30, 9670),
                line("T002", TransactionType.APPROVAL, "2026-04-01T02:00:00Z", 20000, 600, 60, 19340),
                line("T003", TransactionType.CANCEL, "2026-04-01T06:00:00Z", -10000, -300, -30, -9670)))));

        assertThat(JsonMapper.shared().readTree(directory.resolve("2026-04-01/M001.json"))).isEqualTo(
                JsonMapper.shared().readTree("""
                        {
                          "merchantId": "M001",
                          "soldDate": "2026-04-01",
                          "payoutDate": "2026-04-03",
                          "currency": "KRW",
                          "summary": {
                            "approval": { "count": 2, "amount": 30000, "fee": 900, "vat": 90, "payoutAmount": 29010 },
                            "cancel": { "count": 1, "amount": -10000, "fee": -300, "vat": -30, "payoutAmount": -9670 },
                            "total": { "count": 3, "amount": 20000, "fee": 600, "vat": 60, "payoutAmount": 19340 }
                          },
                          "details": [
                            { "transactionId": "T001", "type": "APPROVAL", "transactedAt": "2026-04-01T10:00:00+09:00", "amount": 10000, "feeRate": "0.03", "fee": 300, "vat": 30, "payoutAmount": 9670 },
                            { "transactionId": "T002", "type": "APPROVAL", "transactedAt": "2026-04-01T11:00:00+09:00", "amount": 20000, "feeRate": "0.03", "fee": 600, "vat": 60, "payoutAmount": 19340 },
                            { "transactionId": "T003", "type": "CANCEL", "transactedAt": "2026-04-01T15:00:00+09:00", "amount": -10000, "feeRate": "0.03", "fee": -300, "vat": -30, "payoutAmount": -9670 }
                          ]
                        }
                        """));
    }

    @Test
    void neverWritesUnderCompletedFileNameAndKeepsPreviousReportsWhenWritingFails() throws IOException {
        store().replace(SOLD_DATE, Stream.of(report("M001")));
        String previous = Files.readString(directory.resolve("2026-04-01/M001.json"));
        JsonMapper failing = spy(JsonMapper.builder().build());
        List<Path> written = new ArrayList<>();
        doAnswer(invocation -> {
            Path file = invocation.getArgument(0);
            written.add(file);
            Files.writeString(file, "{\"merchantId\":");
            throw new IllegalStateException("disk full");
        }).when(failing).writeValue(any(Path.class), any());

        assertThatThrownBy(() -> new JsonSettlementReportStore(directory, failing)
                .replace(SOLD_DATE, Stream.of(report("M001"))))
                .hasMessage("disk full");

        assertThat(written).singleElement()
                .satisfies(file -> assertThat(file.getFileName().toString()).doesNotEndWith(".json"));
        assertThat(files()).containsExactly("2026-04-01/M001.json");
        assertThat(directory.resolve("2026-04-01/M001.json")).hasContent(previous);
    }

    @Test
    void publishesNothingWhenLaterReportFails() throws IOException {
        Stream<SettlementReport> reports = Stream.of("M001", "M002").map(merchantId -> {
            if (merchantId.equals("M002")) {
                throw new IllegalStateException("조회 실패");
            }
            return report(merchantId);
        });

        assertThatThrownBy(() -> store().replace(SOLD_DATE, reports)).hasMessage("조회 실패");

        assertThat(files()).isEmpty();
        assertThat(directory.resolve("2026-04-01")).doesNotExist();
    }

    @Test
    void replacesOnlyTheSoldDateAndDropsMerchantsMissingFromNewReports() throws IOException {
        store().replace(SOLD_DATE, Stream.of(report("M001"), report("M002")));
        store().replace(SOLD_DATE.plusDays(1), Stream.of(report("M002")));
        Files.createDirectories(directory.resolve(".2026-04-01.tmp"));
        Files.writeString(directory.resolve(".2026-04-01.tmp/M009.json.tmp"), "{");

        store().replace(SOLD_DATE, Stream.of(report("M001")));

        assertThat(files()).containsExactly("2026-04-01/M001.json", "2026-04-02/M002.json");
    }

    @ParameterizedTest
    @ValueSource(strings = {"../M001", "a/b", "M.001", ""})
    void rejectsMerchantIdThatIsUnsafeAsFileName(String merchantId) throws IOException {
        assertThatThrownBy(() -> store().replace(SOLD_DATE, Stream.of(report(merchantId))))
                .hasMessageContaining("가맹점 ID");

        assertThat(files()).isEmpty();
    }

    private JsonSettlementReportStore store() {
        return new JsonSettlementReportStore(directory);
    }

    private List<String> files() throws IOException {
        try (Stream<Path> paths = Files.walk(directory)) {
            return paths.filter(Files::isRegularFile)
                    .map(file -> directory.relativize(file).toString())
                    .sorted()
                    .toList();
        }
    }

    private static SettlementReport report(String merchantId) {
        return SettlementReport.of(merchantId, SOLD_DATE, List.of(
                line("T001", TransactionType.APPROVAL, "2026-04-01T01:00:00Z", 10000, 300, 30, 9670)));
    }

    private static SettlementLine line(
            String transactionId, TransactionType type, String transactedAt,
            long amount, long fee, long vat, long payoutAmount) {
        return new SettlementLine(transactionId, type, OffsetDateTime.parse(transactedAt).toInstant(),
                LocalDate.parse("2026-04-03"), amount, new BigDecimal("0.03000000"), fee, vat, payoutAmount);
    }
}

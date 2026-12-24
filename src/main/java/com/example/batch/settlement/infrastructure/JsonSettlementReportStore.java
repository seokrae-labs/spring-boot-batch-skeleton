package com.example.batch.settlement.infrastructure;

import com.example.batch.settlement.domain.SettlementReport;
import com.example.batch.settlement.domain.SettlementReportStore;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Component
class JsonSettlementReportStore implements SettlementReportStore {

    private static final Pattern FILE_NAME_SAFE = Pattern.compile("[A-Za-z0-9_-]+");

    private final Path reportDir;
    private final JsonMapper jsonMapper;

    @Autowired
    JsonSettlementReportStore(@Value("${settlement.report-dir:reports}") Path reportDir) {
        this(reportDir, JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build());
    }

    JsonSettlementReportStore(Path reportDir, JsonMapper jsonMapper) {
        this.reportDir = reportDir;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void replace(LocalDate soldDate, Stream<SettlementReport> reports) {
        Path target = reportDir.resolve(soldDate.toString());
        Path staging = reportDir.resolve("." + soldDate + ".tmp");
        Path previous = reportDir.resolve("." + soldDate + ".old");
        try {
            FileSystemUtils.deleteRecursively(staging);
            FileSystemUtils.deleteRecursively(previous);
            Files.createDirectories(staging);
            try {
                reports.forEach(report -> write(staging, report));
                swap(staging, target, previous);
            } finally {
                FileSystemUtils.deleteRecursively(staging);
            }
            FileSystemUtils.deleteRecursively(previous);
        } catch (IOException exception) {
            throw new UncheckedIOException("정산리포트를 쓰지 못했습니다: " + target, exception);
        }
    }

    private void write(Path directory, SettlementReport report) {
        if (!FILE_NAME_SAFE.matcher(report.merchantId()).matches()) {
            throw new IllegalStateException("파일 이름에 쓸 수 없는 가맹점 ID입니다: " + report.merchantId());
        }
        Path file = directory.resolve(report.merchantId() + ".json");
        Path incomplete = directory.resolve(report.merchantId() + ".json.tmp");
        jsonMapper.writeValue(incomplete, SettlementReportJson.from(report));
        try {
            Files.move(incomplete, file, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException exception) {
            throw new UncheckedIOException("정산리포트를 쓰지 못했습니다: " + file, exception);
        }
    }

    private static void swap(Path staging, Path target, Path previous) throws IOException {
        boolean replacing = Files.exists(target);
        if (replacing) {
            Files.move(target, previous, StandardCopyOption.ATOMIC_MOVE);
        }
        try {
            Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException exception) {
            if (replacing) {
                Files.move(previous, target, StandardCopyOption.ATOMIC_MOVE);
            }
            throw exception;
        }
    }
}

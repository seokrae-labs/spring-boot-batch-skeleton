package com.example.batch.shared.batch;

import java.util.List;
import java.util.stream.Stream;
import org.springframework.boot.DefaultApplicationArguments;

public record JobExecutionCommand(Operation operation, long executionId) {

    enum Operation {
        RECOVER, RESTART;

        private boolean matches(String word) {
            return name().equalsIgnoreCase(word);
        }
    }

    private static final String USAGE = "Usage: recover <jobExecutionId> | restart <jobExecutionId>";

    public static String[] launchArguments(String[] args) {
        if (!requested(new DefaultApplicationArguments(args).getNonOptionArgs())) {
            return args;
        }
        return Stream.concat(Stream.of(args), Stream.of("--spring.batch.job.enabled=false"))
                .toArray(String[]::new);
    }

    static boolean requested(List<String> words) {
        return !words.isEmpty() && Stream.of(Operation.values()).anyMatch(operation -> operation.matches(words.get(0)));
    }

    static JobExecutionCommand parse(List<String> words) {
        if (words.size() != 2 || !words.get(1).matches("[0-9]{1,18}")) {
            throw new IllegalArgumentException(USAGE + ", but got " + words);
        }
        Operation operation = Stream.of(Operation.values())
                .filter(candidate -> candidate.matches(words.get(0)))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(USAGE + ", but got " + words));
        return new JobExecutionCommand(operation, Long.parseLong(words.get(1)));
    }
}

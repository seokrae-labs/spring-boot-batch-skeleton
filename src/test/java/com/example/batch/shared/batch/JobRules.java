package com.example.batch.shared.batch;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.infrastructure.item.database.builder.JdbcCursorItemReaderBuilder;
import org.springframework.context.ApplicationContext;

public final class JobRules {

    private static final String CONSTRUCTOR = "<init>";

    private JobRules() {
    }

    public static void assertStepsRunAgainOnRestart(ApplicationContext context, Set<String> exemptStepNames) {
        List<String> problems = new ArrayList<>();
        StepTransactionRules.steps(context, problems).forEach((step, path) -> {
            if (!step.isAllowStartIfComplete() && !exemptStepNames.contains(step.getName())) {
                problems.add(path + " is skipped on restart once it has completed");
            }
        });
        report(problems, "Steps must run again on restart",
                "Set .allowStartIfComplete(true) on the step.");
    }

    public static void assertJobsRejectOverlappingRuns(JavaClasses classes, Set<String> exemptMethods) {
        List<String> problems = new ArrayList<>();
        forEachMethod(classes, exemptMethods, (method, path) -> {
            if (calls(method, JobBuilder.class).contains(CONSTRUCTOR)
                    && !calls(method, OverlappingRunGuard.class).contains(CONSTRUCTOR)) {
                problems.add(path + " builds a job without OverlappingRunGuard");
            }
        });
        report(problems, "Jobs must reject overlapping runs of the same target",
                "Add .listener(new OverlappingRunGuard(jobRepository, \"<target parameter>\")) where the job is built.");
    }

    public static void assertReadersStartOverAndFetchInBatches(JavaClasses classes, Set<String> exemptMethods) {
        List<String> problems = new ArrayList<>();
        forEachMethod(classes, exemptMethods, (method, path) -> {
            Set<String> calls = calls(method, JdbcCursorItemReaderBuilder.class);
            if (!calls.contains("build")) {
                return;
            }
            for (String required : List.of("fetchSize", "saveState")) {
                if (!calls.contains(required)) {
                    problems.add(path + " builds a reader without ." + required + "(...)");
                }
            }
        });
        report(problems, "Readers must start over on restart and fetch rows in batches",
                "Set .saveState(false) and .fetchSize(...) where the reader is built.");
    }

    private static void forEachMethod(
            JavaClasses classes, Set<String> exemptMethods, BiConsumer<JavaCodeUnit, String> check) {
        classes.stream()
                .flatMap(type -> type.getCodeUnits().stream())
                .forEach(method -> {
                    String path = method.getOwner().getSimpleName() + "." + method.getName();
                    if (!exemptMethods.contains(path)) {
                        check.accept(method, path);
                    }
                });
    }

    private static Set<String> calls(JavaCodeUnit method, Class<?> target) {
        return method.getCallsFromSelf().stream()
                .filter(call -> call.getTargetOwner().isAssignableTo(target))
                .map(call -> call.getTarget().getName())
                .collect(Collectors.toSet());
    }

    private static void report(List<String> problems, String rule, String fix) {
        if (!problems.isEmpty()) {
            problems.sort(null);
            throw new AssertionError(rule + ":\n  " + String.join("\n  ", problems) + "\n" + fix);
        }
    }
}

package com.example.batch.shared.batch;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.step.ListableStepLocator;
import org.springframework.batch.core.step.Step;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.util.ReflectionUtils;

public final class StepTransactionRules {

    private StepTransactionRules() {
    }

    public static void assertStepsUseTransactionManager(
            ApplicationContext context, PlatformTransactionManager expected, Set<String> exemptStepNames) {
        List<String> problems = new ArrayList<>();
        steps(context, problems).forEach((step, path) -> {
            if (exemptStepNames.contains(step.getName())) {
                return;
            }
            Field field = ReflectionUtils.findField(step.getClass(), "transactionManager");
            if (field == null) {
                problems.add(path + ": cannot read the transaction manager (" + step.getClass().getName() + ")");
                return;
            }
            ReflectionUtils.makeAccessible(field);
            Object actual = ReflectionUtils.getField(field, step);
            if (actual != expected) {
                problems.add(path + " uses "
                        + (actual == null ? "no transaction manager" : actual.getClass().getSimpleName()));
            }
        });

        if (!problems.isEmpty()) {
            problems.sort(null);
            throw new AssertionError("Steps must run in the business database transaction:\n  "
                    + String.join("\n  ", problems)
                    + "\nSet .transactionManager(...) on the step, or exempt a step that does not write to the database.");
        }
    }

    static Map<Step, String> steps(ApplicationContext context, List<String> problems) {
        Map<Step, String> steps = new IdentityHashMap<>();
        context.getBeansOfType(Step.class).values().forEach(step -> steps.put(step, step.getName()));
        for (Job job : context.getBeansOfType(Job.class).values()) {
            if (!(job instanceof ListableStepLocator locator)) {
                problems.add(job.getName() + ": steps cannot be listed (" + job.getClass().getName() + ")");
                continue;
            }
            for (String stepName : locator.getStepNames()) {
                steps.put(locator.getStep(stepName), job.getName() + "." + stepName);
            }
        }
        return steps;
    }
}

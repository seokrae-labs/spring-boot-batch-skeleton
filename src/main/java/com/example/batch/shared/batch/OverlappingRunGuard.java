package com.example.batch.shared.batch;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameter;
import org.springframework.batch.core.listener.JobExecutionListener;
import org.springframework.batch.core.repository.JobRepository;

public class OverlappingRunGuard implements JobExecutionListener {

    private final JobRepository jobRepository;
    private final List<String> targetParameters;

    public OverlappingRunGuard(JobRepository jobRepository, String... targetParameters) {
        this.jobRepository = jobRepository;
        this.targetParameters = List.of(targetParameters);
    }

    @Override
    public void beforeJob(JobExecution jobExecution) {
        String jobName = jobExecution.getJobInstance().getJobName();
        List<Long> overlapping = jobRepository.findRunningJobExecutions(jobName).stream()
                .filter(other -> other.getId() != jobExecution.getId())
                .filter(other -> hasSameTarget(other, jobExecution))
                .map(JobExecution::getId)
                .sorted()
                .toList();
        if (!overlapping.isEmpty()) {
            throw new IllegalStateException("%s with %s has not ended in job execution %s. "
                    .formatted(jobName, describeTarget(jobExecution), overlapping)
                    + "Wait for it to end, or run recover after checking that its process is gone");
        }
    }

    private boolean hasSameTarget(JobExecution first, JobExecution second) {
        return targetParameters.stream().allMatch(name -> Objects.equals(value(first, name), value(second, name)));
    }

    private String describeTarget(JobExecution jobExecution) {
        return targetParameters.stream()
                .map(name -> name + "=" + value(jobExecution, name))
                .collect(Collectors.joining(", "));
    }

    private static String value(JobExecution jobExecution, String name) {
        JobParameter<?> parameter = jobExecution.getJobParameters().getParameter(name);
        return parameter == null ? null : String.valueOf(parameter.value());
    }
}

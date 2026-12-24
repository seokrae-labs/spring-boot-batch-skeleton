package com.example.batch.shared.batch;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JobExecutionCommandTest {

    @ParameterizedTest
    @ValueSource(strings = {"recover 1", "restart 1", "--any.option=value recover 1"})
    void disablesJobLaunchForCommand(String line) {
        String[] args = line.split(" ");

        assertThat(JobExecutionCommand.launchArguments(args))
                .startsWith(args)
                .endsWith("--spring.batch.job.enabled=false")
                .hasSize(args.length + 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"soldDate=2026-04-01", "--spring.batch.job.name=recover", "name=restart"})
    void keepsArgumentsOfJobLaunch(String argument) {
        assertThat(JobExecutionCommand.launchArguments(new String[] {argument})).containsExactly(argument);
    }

    @Test
    void keepsEmptyArguments() {
        assertThat(JobExecutionCommand.launchArguments(new String[0])).isEmpty();
    }
}

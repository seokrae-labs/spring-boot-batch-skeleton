package com.example.batch.shared.batch;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.batch.autoconfigure.BatchProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class RequiredJobNameConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(BatchPropertiesConfig.class, RequiredJobNameConfig.class);

    @ParameterizedTest
    @ValueSource(strings = {"spring.batch.job.name=", "spring.batch.job.name= ", "unrelated=value"})
    void failsWithoutJobName(String property) {
        contextRunner.withPropertyValues(property).run(context -> assertThat(context)
                .getFailure()
                .rootCause()
                .hasMessageStartingWith("spring.batch.job.name is required"));
    }

    @Test
    void startsWithJobName() {
        contextRunner
                .withPropertyValues("spring.batch.job.name=anyJob")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void doesNotRequireJobNameWhenJobLaunchIsDisabled() {
        contextRunner
                .withPropertyValues("spring.batch.job.enabled=false")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(BatchProperties.class)
    static class BatchPropertiesConfig {
    }
}

package com.example.batch.shared.batch;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.batch.autoconfigure.BatchProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty(name = "spring.batch.job.enabled", matchIfMissing = true)
class RequiredJobNameConfig {

    RequiredJobNameConfig(BatchProperties properties) {
        Assert.state(
                StringUtils.hasText(properties.getJob().getName()),
                "spring.batch.job.name is required. Example: --spring.batch.job.name=<job name>");
    }
}

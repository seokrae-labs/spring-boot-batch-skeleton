package com.example.batch.shared.batch;

import org.springframework.batch.core.job.AbstractJob;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class RunningJobStopperConfig {

    @Bean
    static RunningJobStopper runningJobStopper() {
        return new RunningJobStopper();
    }

    @Bean
    static BeanPostProcessor runningJobStopperRegistrar(ObjectProvider<RunningJobStopper> stopper) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof AbstractJob job) {
                    job.registerJobExecutionListener(stopper.getObject());
                }
                if (bean instanceof JobOperator jobOperator) {
                    return stopper.getObject().track(jobOperator);
                }
                return bean;
            }
        };
    }
}

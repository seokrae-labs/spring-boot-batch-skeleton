package com.example.batch.shared.batch;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.aopalliance.intercept.MethodInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.listener.JobExecutionListener;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.context.SmartLifecycle;
import org.springframework.core.Ordered;

class RunningJobStopper implements JobExecutionListener, SmartLifecycle, Ordered {

    private static final Logger log = LoggerFactory.getLogger(RunningJobStopper.class);
    private static final long CHECK_INTERVAL_MILLIS = 100;

    private final AtomicInteger operatorCalls = new AtomicInteger();
    private final Set<JobExecution> executions = ConcurrentHashMap.newKeySet();
    private volatile boolean started;
    private volatile boolean stopping;

    JobOperator track(JobOperator jobOperator) {
        ProxyFactory factory = new ProxyFactory(jobOperator);
        factory.addAdvice((MethodInterceptor) invocation -> {
            operatorCalls.incrementAndGet();
            try {
                if (stopping) {
                    throw new IllegalStateException("The application is shutting down");
                }
                return invocation.proceed();
            } finally {
                operatorCalls.decrementAndGet();
            }
        });
        return (JobOperator) factory.getProxy();
    }

    @Override
    public void beforeJob(JobExecution jobExecution) {
        executions.add(jobExecution);
    }

    @Override
    public void afterJob(JobExecution jobExecution) {
        executions.remove(jobExecution);
    }

    @Override
    public void start() {
        stopping = false;
        started = true;
    }

    @Override
    public void stop(Runnable callback) {
        Thread.ofPlatform().daemon().name("job-stopper").start(() -> {
            try {
                stop();
            } finally {
                callback.run();
            }
        });
    }

    @Override
    public void stop() {
        stopping = true;
        try {
            if (inProgress()) {
                log.info("Stopping running jobs before shutdown");
                while (inProgress()) {
                    executions.forEach(RunningJobStopper::requestStop);
                    Thread.sleep(CHECK_INTERVAL_MILLIS);
                }
                log.info("All running jobs ended before shutdown");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } finally {
            started = false;
        }
    }

    private boolean inProgress() {
        return operatorCalls.get() > 0 || !executions.isEmpty();
    }

    private static void requestStop(JobExecution execution) {
        execution.getStepExecutions().stream()
                .filter(step -> step.getStatus().isRunning())
                .forEach(StepExecution::setTerminateOnly);
    }

    @Override
    public boolean isRunning() {
        return started;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}

package com.jobscheduler.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "scheduler")
public record SchedulerProperties(
        @DefaultValue("") String workerId,
        @DefaultValue("4") int workerThreads,
        @DefaultValue("4") int queueCapacity,
        @DefaultValue("30") int leaseSeconds,
        @DefaultValue("2") int baseBackoffSeconds,
        @DefaultValue("300") int maxBackoffSeconds,
        @DefaultValue("true") boolean redisLockEnabled) {
}

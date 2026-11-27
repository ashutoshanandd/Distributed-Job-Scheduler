package com.jobscheduler.job;

public enum ExecutionStatus {
    RUNNING,
    SUCCESS,
    FAILED,
    LOST,     // worker crashed / lease expired
    SKIPPED   // claimed but not run because another worker held the Redis lock
}

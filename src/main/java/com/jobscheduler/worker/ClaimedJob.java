package com.jobscheduler.worker;

import com.jobscheduler.job.JobType;

/** Immutable snapshot of a job a worker has just claimed (safe to hand to another thread). */
public record ClaimedJob(Long jobId, JobType type, String payload, int attempt, Long executionId) {
}

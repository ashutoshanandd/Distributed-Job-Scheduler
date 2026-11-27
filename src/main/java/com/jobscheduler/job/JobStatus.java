package com.jobscheduler.job;

public enum JobStatus {
    PENDING,    // waiting for run_at (also used for "waiting to retry" and "next cron occurrence")
    RUNNING,    // claimed by a worker, lease active
    COMPLETED,  // one-off job finished successfully
    CANCELLED,  // cancelled by the user before it started
    DEAD        // exhausted all retries (dead-letter state)
}

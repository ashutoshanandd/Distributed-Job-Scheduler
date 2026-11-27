package com.jobscheduler.worker;

import com.jobscheduler.job.JobType;

public interface JobHandler {

    JobType type();

    void execute(ClaimedJob job) throws Exception;

    default String executeWithResult(ClaimedJob job) throws Exception {
        execute(job);
        return null;
    }
}
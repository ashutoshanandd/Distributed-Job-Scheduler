package com.jobscheduler.worker.handlers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobscheduler.worker.ClaimedJob;
import com.jobscheduler.worker.JobHandler;

import lombok.extern.slf4j.Slf4j;

/**
 * Demo handlers: sleep to simulate work. Replace the body with real logic (SMTP, PDF library, payment API...).
 *
 * Test retries by submitting a payload like {"failTimes": 2}: the first 2 attempts throw, the 3rd succeeds.
 * {"failTimes": 99} always fails, so after max attempts the job goes DEAD.
 */
@Slf4j
public abstract class SimulatedJobHandler implements JobHandler {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    protected abstract long workMillis();

    @Override
    public void execute(ClaimedJob job) throws Exception {
        log.info("[{}] job={} attempt={} started", type(), job.jobId(), job.attempt());
        Thread.sleep(workMillis());
        if (job.attempt() <= failTimes(job.payload())) {
            throw new IllegalStateException("Simulated failure on attempt " + job.attempt());
        }
        log.info("[{}] job={} attempt={} finished", type(), job.jobId(), job.attempt());
    }

    private static int failTimes(String payload) {
        try {
            JsonNode n = MAPPER.readTree(payload == null ? "{}" : payload).get("failTimes");
            return n == null ? 0 : n.asInt(0);
        } catch (Exception e) {
            return 0;
        }
    }
}

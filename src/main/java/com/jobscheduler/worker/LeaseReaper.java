package com.jobscheduler.worker;

import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jobscheduler.common.TimeUtil;
import com.jobscheduler.job.JobRepository;
import com.jobscheduler.job.JobStatus;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Crash recovery. If a worker dies mid-job, nobody heartbeats its lease; once locked_until passes, any instance's
 * reaper requeues the job (with retry/backoff accounting). Running reapers on every instance is safe: the
 * per-job row lock + re-check in JobLifecycleService.onLeaseExpired makes it idempotent.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class LeaseReaper {

    private final JobRepository jobs;
    private final JobLifecycleService lifecycle;

    @Scheduled(fixedDelayString = "${scheduler.reaper-interval-ms:15000}")
    public void reap() {
        List<Long> expired;
        try {
            expired = jobs.findExpiredIds(JobStatus.RUNNING, TimeUtil.nowUtc(), PageRequest.of(0, 100));
        } catch (Exception e) {
            log.warn("Reaper query failed: {}", e.getMessage());
            return;
        }
        for (Long id : expired) {
            try {
                lifecycle.onLeaseExpired(id);
            } catch (Exception e) {
                log.warn("Reaper could not recover job {}: {}", id, e.getMessage());
            }
        }
    }
}

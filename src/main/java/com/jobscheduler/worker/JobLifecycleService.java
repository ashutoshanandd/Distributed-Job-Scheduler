package com.jobscheduler.worker;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jobscheduler.common.TimeUtil;
import com.jobscheduler.config.SchedulerProperties;
import com.jobscheduler.job.ExecutionStatus;
import com.jobscheduler.job.Job;
import com.jobscheduler.job.JobExecutionRepository;
import com.jobscheduler.job.JobRepository;
import com.jobscheduler.job.JobStatus;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Every job state transition after execution lives here: success, failure + retry, dead-lettering,
 * recurring rescheduling, lease expiry. Each takes a row lock (SELECT ... FOR UPDATE) on the job and verifies
 * this worker still owns it, so stale results from a presumed-dead worker are ignored.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class JobLifecycleService {

    private final JobRepository jobs;
    private final JobExecutionRepository executions;
    private final SchedulerProperties props;

    @Transactional
    public void onSuccess(Long jobId, String workerId, Long executionId, String result) {

        Job job = lockOwnedJob(jobId, workerId);

        if (job == null) {
            return;
        }

        closeExecution(executionId, ExecutionStatus.SUCCESS, null, result);

        job.setLastError(null);
        scheduleNextOrComplete(job);
    }

    @Transactional
    public void onFailure(Long jobId, String workerId, Long executionId, Throwable error) {

        Job job = lockOwnedJob(jobId, workerId);

        if (job == null) {
            return;
        }

        String message = describe(error);

        closeExecution(executionId, ExecutionStatus.FAILED, message, null);

        applyFailure(job, message);
    }

    /** Claimed but not run (Redis guard said another worker has it). Give the attempt back and retry soon. */
    @Transactional
    public void onSkipped(Long jobId, String workerId, Long executionId, String reason) {

        Job job = lockOwnedJob(jobId, workerId);

        if (job == null) {
            return;
        }

        closeExecution(executionId, ExecutionStatus.SKIPPED, reason, null);

        job.setStatus(JobStatus.PENDING);
        job.setRunAt(TimeUtil.nowUtc().plusSeconds(5));
        job.setAttemptCount(Math.max(0, job.getAttemptCount() - 1));

        clearLock(job);
    }

    /** Called by the reaper for a RUNNING job whose lease ran out (worker crashed or hung). */
    @Transactional
    public void onLeaseExpired(Long jobId) {
        Job job = jobs.findByIdForUpdate(jobId).orElse(null);
        LocalDateTime now = TimeUtil.nowUtc();
        // Re-check under the lock: another reaper may have handled it, or a heartbeat may have just landed.
        if (job == null || job.getStatus() != JobStatus.RUNNING
                || job.getLockedUntil() == null || !job.getLockedUntil().isBefore(now)) {
            return;
        }
        String message = "Worker " + job.getLockedBy() + " lost its lease (presumed crashed)";
        executions.markLost(jobId, ExecutionStatus.RUNNING, ExecutionStatus.LOST, now, message);
        log.warn("Job {} recovered by reaper: {}", jobId, message);
        applyFailure(job, message);
    }

    // ---------------------------------------------------------------------------------------------

    private void applyFailure(Job job, String message) {
        job.setLastError(message);
        if (job.getAttemptCount() < job.getMaxAttempts()) {
            LocalDateTime next = TimeUtil.nowUtc().plus(backoff(job.getAttemptCount()));
            job.setStatus(JobStatus.PENDING);
            job.setRunAt(next);
            clearLock(job);
            log.info("Job {} failed (attempt {}/{}); retry at {}", job.getId(), job.getAttemptCount(),
                    job.getMaxAttempts(), next);
        } else if (job.getCronExpression() != null) {
            log.warn("Recurring job {} exhausted retries; skipping to next occurrence", job.getId());
            scheduleNextOrComplete(job);
        } else {
            job.setStatus(JobStatus.DEAD);
            clearLock(job);
            log.error("Job {} is DEAD after {} attempts: {}", job.getId(), job.getAttemptCount(), message);
        }
    }

    /** One-off job -> COMPLETED. Recurring job -> PENDING at the next cron fire time, attempts reset. */
    private void scheduleNextOrComplete(Job job) {
        LocalDateTime next = null;
        if (job.getCronExpression() != null) {
            // Computed from "now", not from the previous run_at, so downtime never causes a burst of catch-up runs.
            next = CronExpression.parse(job.getCronExpression()).next(TimeUtil.nowUtc());
        }
        if (next == null) {
            job.setStatus(JobStatus.COMPLETED);
        } else {
            job.setStatus(JobStatus.PENDING);
            job.setRunAt(next);
            job.setAttemptCount(0);
        }
        clearLock(job);
    }

    /** Exponential backoff with up to 20% jitter: base * 2^(attempt-1), capped. */
    private Duration backoff(int attempt) {
        long base = props.baseBackoffSeconds();
        long delay = Math.min((long) props.maxBackoffSeconds(), base * (1L << Math.min(Math.max(attempt - 1, 0), 20)));
        long jitter = ThreadLocalRandom.current().nextLong(delay / 5 + 1);
        return Duration.ofSeconds(delay + jitter);
    }

    private Job lockOwnedJob(Long jobId, String workerId) {
        Job job = jobs.findByIdForUpdate(jobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.RUNNING || !workerId.equals(job.getLockedBy())) {
            log.warn("Ignoring stale result for job {} from worker {} (no longer owned)", jobId, workerId);
            return null;
        }
        return job;
    }

    private void closeExecution(
            Long executionId,
            ExecutionStatus status,
            String error,
            String result
    ) {
        executions.findById(executionId).ifPresent(e -> {
            LocalDateTime now = TimeUtil.nowUtc();

            e.setStatus(status);
            e.setFinishedAt(now);
            e.setDurationMs(
                    Duration.between(e.getStartedAt(), now).toMillis()
            );
            e.setErrorMessage(error);
            e.setResult(result);
        });
    }

    private static void clearLock(Job job) {
        job.setLockedBy(null);
        job.setLockedUntil(null);
    }

    private static String describe(Throwable t) {
        String text = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
        return text.length() > 1000 ? text.substring(0, 1000) : text;
    }
}

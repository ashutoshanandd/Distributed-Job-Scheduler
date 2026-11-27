package com.jobscheduler.worker;

import java.net.InetAddress;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jobscheduler.common.TimeUtil;
import com.jobscheduler.config.SchedulerProperties;
import com.jobscheduler.job.JobRepository;
import com.jobscheduler.job.JobStatus;
import com.jobscheduler.job.JobType;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

/**
 * The worker loop that runs inside every app instance:
 * poll -> claim (SKIP LOCKED) -> run on a bounded thread pool -> record result.
 * Run several instances and they compete safely for the same queue.
 */
@Component
@Slf4j
public class JobWorker {

    private final String workerId;
    private final SchedulerProperties props;
    private final JobClaimService claimService;
    private final JobLifecycleService lifecycle;
    private final JobRepository jobs;
    private final RedisLockService redisLock;
    private final Map<JobType, JobHandler> handlers = new EnumMap<>(JobType.class);
    private final ThreadPoolExecutor pool;
    private final AtomicInteger inFlight = new AtomicInteger();
    private volatile boolean shuttingDown = false;

    public JobWorker(SchedulerProperties props, JobClaimService claimService, JobLifecycleService lifecycle,
                     JobRepository jobs, RedisLockService redisLock, List<JobHandler> handlerBeans) {
        this.props = props;
        this.claimService = claimService;
        this.lifecycle = lifecycle;
        this.jobs = jobs;
        this.redisLock = redisLock;
        handlerBeans.forEach(h -> handlers.put(h.type(), h));
        this.workerId = (props.workerId() == null || props.workerId().isBlank())
                ? hostName() + "-" + UUID.randomUUID().toString().substring(0, 4)
                : props.workerId();

        AtomicInteger threadNo = new AtomicInteger();
        this.pool = new ThreadPoolExecutor(
                props.workerThreads(), props.workerThreads(), 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(Math.max(1, props.queueCapacity())),
                r -> new Thread(r, "job-runner-" + threadNo.incrementAndGet()),
                new ThreadPoolExecutor.AbortPolicy());
        log.info("Worker {} started with {} threads, handlers={}", workerId, props.workerThreads(), handlers.keySet());
    }

    /**
     * Back-pressure: we only claim as many jobs as we have free threads (in-flight count), so we never hold
     * claimed-but-idle jobs that another, less busy worker could be running.
     */
    @Scheduled(fixedDelayString = "${scheduler.poll-interval-ms:1000}")
    public void poll() {
        if (shuttingDown) {
            return;
        }
        int free = props.workerThreads() - inFlight.get();
        if (free <= 0) {
            return;
        }
        List<ClaimedJob> claimed;
        try {
            claimed = claimService.claim(workerId, free);
        } catch (Exception e) {
            log.error("Claim failed: {}", e.getMessage());
            return;
        }
        for (ClaimedJob job : claimed) {
            inFlight.incrementAndGet();
            try {
                pool.execute(() -> run(job));
            } catch (RejectedExecutionException e) {
                inFlight.decrementAndGet();
                safely(() -> lifecycle.onFailure(job.jobId(), workerId, job.executionId(), e));
            }
        }
    }

    /** Heartbeat: keep the lease alive for jobs we are still running, so the reaper doesn't steal them. */
    @Scheduled(fixedDelayString = "${scheduler.heartbeat-interval-ms:10000}")
    public void heartbeat() {
        if (inFlight.get() == 0) {
            return;
        }
        try {
            jobs.extendLeases(workerId, JobStatus.RUNNING, TimeUtil.nowUtc().plusSeconds(props.leaseSeconds()));
        } catch (Exception e) {
            log.warn("Heartbeat failed: {}", e.getMessage());
        }
    }

    private void run(ClaimedJob job) {

        String lockKey = "job-lock:" + job.jobId();
        boolean useRedis = props.redisLockEnabled();

        try {
            if (useRedis && !redisLock.tryLock(
                    lockKey,
                    workerId,
                    Duration.ofSeconds(props.leaseSeconds() * 2L))) {

                log.warn("Job {} is locked in Redis by another worker; skipping", job.jobId());

                safely(() -> lifecycle.onSkipped(
                        job.jobId(),
                        workerId,
                        job.executionId(),
                        "Skipped: Redis lock held by another worker"
                ));

                return;
            }

            String result;

            try {
                JobHandler handler = handlers.get(job.type());

                if (handler == null) {
                    throw new IllegalStateException(
                            "No handler registered for " + job.type()
                    );
                }

                // Execute job and capture its result
                result = handler.executeWithResult(job);

            } catch (Throwable t) {

                log.warn("Job {} (attempt {}) failed: {}",
                        job.jobId(), job.attempt(), t.toString());

                safely(() -> lifecycle.onFailure(
                        job.jobId(),
                        workerId,
                        job.executionId(),
                        t
                ));

                return;
            }

            // Pass execution result to lifecycle service
            safely(() -> lifecycle.onSuccess(
                    job.jobId(),
                    workerId,
                    job.executionId(),
                    result
            ));

        } finally {

            if (useRedis) {
                redisLock.unlock(lockKey, workerId);
            }

            inFlight.decrementAndGet();
        }
    }

    /** If recording the result fails (DB blip), the job stays RUNNING, its lease expires, and the reaper recovers it. */
    private void safely(Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.error("Could not record job result: {}", e.getMessage());
        }
    }

    /** Graceful shutdown: stop claiming, let running jobs finish (up to 20s). */
    @PreDestroy
    public void shutdown() {
        shuttingDown = true;
        pool.shutdown();
        try {
            if (!pool.awaitTermination(20, TimeUnit.SECONDS)) {
                pool.shutdownNow();
            }
        } catch (InterruptedException e) {
            pool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static String hostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "worker";
        }
    }
}

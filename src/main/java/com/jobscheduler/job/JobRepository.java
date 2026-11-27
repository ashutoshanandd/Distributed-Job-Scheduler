package com.jobscheduler.job;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.LockModeType;

public interface JobRepository extends JpaRepository<Job, Long> {

    interface StatusCount {
        JobStatus getStatus();

        long getCnt();
    }

    Optional<Job> findByIdAndUserId(Long id, Long userId);

    Optional<Job> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    Page<Job> findByUserId(Long userId, Pageable pageable);

    Page<Job> findByUserIdAndStatus(Long userId, JobStatus status, Pageable pageable);

    List<Job> findByUserIdAndStatusOrderByRunAtAsc(Long userId, JobStatus status, Pageable pageable);

    /** Row lock on a single job; used for every state transition after execution. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from Job j where j.id = :id")
    Optional<Job> findByIdForUpdate(@Param("id") Long id);

    /**
     * THE CLAIM QUERY. Locks up to :limit due jobs, highest priority first, and silently skips any row
     * another worker's transaction already holds. Needs MySQL 8.0.1+. Must run inside a transaction.
     */
    @Query(value = "SELECT id FROM jobs WHERE status = 'PENDING' AND run_at <= :now "
            + "ORDER BY priority DESC, run_at ASC, id ASC LIMIT :limit FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<Long> lockDueJobIds(@Param("now") LocalDateTime now, @Param("limit") int limit);

    @Modifying(clearAutomatically = true)
    @Query("update Job j set j.status = :running, j.lockedBy = :worker, j.lockedUntil = :until, "
            + "j.attemptCount = j.attemptCount + 1, j.updatedAt = :now where j.id in :ids")
    int markRunning(@Param("ids") List<Long> ids,
                    @Param("running") JobStatus running,
                    @Param("worker") String worker,
                    @Param("until") LocalDateTime until,
                    @Param("now") LocalDateTime now);

    /** Heartbeat: push the lease forward for everything this worker is currently running. */
    @Transactional
    @Modifying
    @Query("update Job j set j.lockedUntil = :until where j.lockedBy = :worker and j.status = :running")
    int extendLeases(@Param("worker") String worker,
                     @Param("running") JobStatus running,
                     @Param("until") LocalDateTime until);

    /** Atomic cancel: only succeeds if the job has not been claimed yet. */
    @Modifying(clearAutomatically = true)
    @Query("update Job j set j.status = :cancelled, j.updatedAt = :now "
            + "where j.id = :id and j.userId = :userId and j.status = :pending")
    int cancelIfPending(@Param("id") Long id,
                        @Param("userId") Long userId,
                        @Param("pending") JobStatus pending,
                        @Param("cancelled") JobStatus cancelled,
                        @Param("now") LocalDateTime now);

    @Query("select j.id from Job j where j.status = :running and j.lockedUntil < :now order by j.id")
    List<Long> findExpiredIds(@Param("running") JobStatus running,
                              @Param("now") LocalDateTime now,
                              Pageable pageable);

    @Query("select j.status as status, count(j) as cnt from Job j where j.userId = :userId group by j.status")
    List<StatusCount> countByStatus(@Param("userId") Long userId);
}

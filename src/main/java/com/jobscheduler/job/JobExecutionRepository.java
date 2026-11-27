package com.jobscheduler.job;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobExecutionRepository extends JpaRepository<JobExecution, Long> {

    interface ExecutionCount {
        ExecutionStatus getStatus();

        long getCnt();
    }

    List<JobExecution> findByJobIdOrderByStartedAtDesc(Long jobId);

    /** Not clearAutomatically on purpose: callers hold managed Job entities in the same transaction. */
    @Modifying
    @Query("update JobExecution e set e.status = :lost, e.finishedAt = :now, e.errorMessage = :msg "
            + "where e.jobId = :jobId and e.status = :running")
    int markLost(@Param("jobId") Long jobId,
                 @Param("running") ExecutionStatus running,
                 @Param("lost") ExecutionStatus lost,
                 @Param("now") LocalDateTime now,
                 @Param("msg") String msg);

    @Query("select e.status as status, count(e) as cnt from JobExecution e, Job j "
            + "where e.jobId = j.id and j.userId = :userId group by e.status")
    List<ExecutionCount> countByStatus(@Param("userId") Long userId);

    @Query("select avg(e.durationMs) from JobExecution e, Job j "
            + "where e.jobId = j.id and j.userId = :userId and e.status = :status")
    Double averageDurationMs(@Param("userId") Long userId, @Param("status") ExecutionStatus status);

    @Query("select e from JobExecution e, Job j where e.jobId = j.id and j.userId = :userId "
            + "and e.status in :statuses order by e.startedAt desc")
    List<JobExecution> findRecentByStatuses(@Param("userId") Long userId,
                                            @Param("statuses") Collection<ExecutionStatus> statuses,
                                            Pageable pageable);
}

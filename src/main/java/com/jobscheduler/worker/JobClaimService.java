package com.jobscheduler.worker;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jobscheduler.common.TimeUtil;
import com.jobscheduler.config.SchedulerProperties;
import com.jobscheduler.job.ExecutionStatus;
import com.jobscheduler.job.Job;
import com.jobscheduler.job.JobExecution;
import com.jobscheduler.job.JobExecutionRepository;
import com.jobscheduler.job.JobRepository;
import com.jobscheduler.job.JobStatus;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class JobClaimService {

    private final JobRepository jobs;
    private final JobExecutionRepository executions;
    private final SchedulerProperties props;

    /**
     * Atomically claims up to {@code limit} due jobs for this worker.
     *
     * 1. SELECT ... FOR UPDATE SKIP LOCKED  -> row-locks due jobs; rows locked by other workers are skipped
     * 2. UPDATE status=RUNNING, locked_by, locked_until (the lease), attempt_count+1
     * 3. INSERT a job_executions row per job
     * All in ONE transaction, so two workers can never claim the same job.
     */
    @Transactional
    public List<ClaimedJob> claim(String workerId, int limit) {
        LocalDateTime now = TimeUtil.nowUtc();
        List<Long> ids = jobs.lockDueJobIds(now, limit);
        if (ids.isEmpty()) {
            return List.of();
        }

        jobs.markRunning(ids, JobStatus.RUNNING, workerId, now.plusSeconds(props.leaseSeconds()), now);

        List<Job> claimed = new ArrayList<>(jobs.findAllById(ids));
        claimed.sort(Comparator.comparingInt(Job::getPriority).reversed().thenComparing(Job::getRunAt));

        List<ClaimedJob> result = new ArrayList<>(claimed.size());
        for (Job job : claimed) {
            JobExecution ex = new JobExecution();
            ex.setJobId(job.getId());
            ex.setAttempt(job.getAttemptCount());
            ex.setWorkerId(workerId);
            ex.setStatus(ExecutionStatus.RUNNING);
            ex.setStartedAt(now);
            executions.save(ex);
            result.add(new ClaimedJob(job.getId(), job.getJobType(), job.getPayload(),
                    job.getAttemptCount(), ex.getId()));
        }
        return result;
    }
}

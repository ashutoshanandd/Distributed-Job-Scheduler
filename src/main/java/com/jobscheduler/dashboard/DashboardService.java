package com.jobscheduler.dashboard;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jobscheduler.job.ExecutionStatus;
import com.jobscheduler.job.Job;
import com.jobscheduler.job.JobExecution;
import com.jobscheduler.job.JobExecutionRepository;
import com.jobscheduler.job.JobRepository;
import com.jobscheduler.job.JobStatus;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

    private final JobRepository jobs;
    private final JobExecutionRepository executions;

    public record Summary(Map<JobStatus, Long> jobsByStatus,
                          Map<ExecutionStatus, Long> executionsByStatus,
                          double successRatePercent,
                          Double avgSuccessDurationMs) {}

    public Summary summary(Long userId) {
        Map<JobStatus, Long> jobCounts = new EnumMap<>(JobStatus.class);
        for (JobStatus s : JobStatus.values()) {
            jobCounts.put(s, 0L);
        }
        jobs.countByStatus(userId).forEach(c -> jobCounts.put(c.getStatus(), c.getCnt()));

        Map<ExecutionStatus, Long> execCounts = new EnumMap<>(ExecutionStatus.class);
        for (ExecutionStatus s : ExecutionStatus.values()) {
            execCounts.put(s, 0L);
        }
        executions.countByStatus(userId).forEach(c -> execCounts.put(c.getStatus(), c.getCnt()));

        long success = execCounts.get(ExecutionStatus.SUCCESS);
        long finished = success + execCounts.get(ExecutionStatus.FAILED) + execCounts.get(ExecutionStatus.LOST);
        double rate = finished == 0 ? 0.0 : Math.round(success * 1000.0 / finished) / 10.0;

        Double avg = executions.averageDurationMs(userId, ExecutionStatus.SUCCESS);
        return new Summary(jobCounts, execCounts, rate, avg);
    }

    public List<JobExecution> recentFailures(Long userId, int limit) {
        return executions.findRecentByStatuses(userId,
                Set.of(ExecutionStatus.FAILED, ExecutionStatus.LOST),
                PageRequest.of(0, Math.min(Math.max(limit, 1), 100)));
    }

    public List<Job> upcoming(Long userId, int limit) {
        return jobs.findByUserIdAndStatusOrderByRunAtAsc(userId, JobStatus.PENDING,
                PageRequest.of(0, Math.min(Math.max(limit, 1), 100)));
    }
}

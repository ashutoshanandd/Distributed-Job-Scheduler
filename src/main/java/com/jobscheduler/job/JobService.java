package com.jobscheduler.job;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobscheduler.common.ApiException;
import com.jobscheduler.common.TimeUtil;
import com.jobscheduler.job.JobDtos.CreateJobRequest;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class JobService {

    private static final int MAX_PAYLOAD_CHARS = 60_000;

    private final JobRepository jobs;
    private final JobExecutionRepository executions;

    // PDF download dependencies
    private final ObjectMapper objectMapper;

    @Value("${scheduler.pdf.storage-path:generated-pdfs}")
    private String pdfStoragePath;

    public record SubmitResult(Job job, boolean created) {}

    /**
     * Not @Transactional on purpose: if two identical idempotent requests race,
     * the loser's save() fails with a unique-constraint violation, and we
     * recover by returning the winner's job instead of a 500.
     */
    public SubmitResult submit(Long userId, CreateJobRequest req, String idempotencyKey) {

        String key = (idempotencyKey == null || idempotencyKey.isBlank())
                ? null
                : idempotencyKey.trim();

        if (key != null && key.length() > 100) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must be at most 100 characters"
            );
        }

        if (key != null) {
            Optional<Job> existing = jobs.findByUserIdAndIdempotencyKey(userId, key);

            if (existing.isPresent()) {
                return new SubmitResult(existing.get(), false);
            }
        }

        Job job = buildJob(userId, req, key);

        try {
            return new SubmitResult(jobs.save(job), true);

        } catch (DataIntegrityViolationException e) {

            if (key != null) {
                return jobs.findByUserIdAndIdempotencyKey(userId, key)
                        .map(j -> new SubmitResult(j, false))
                        .orElseThrow(() -> e);
            }

            throw e;
        }
    }

    private Job buildJob(Long userId, CreateJobRequest req, String key) {

        String payload = req.payload() == null
                ? "{}"
                : req.payload().toString();

        if (payload.length() > MAX_PAYLOAD_CHARS) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Payload too large"
            );
        }

        CronExpression cron = null;

        String cronText = req.cronExpression() == null
                ? null
                : req.cronExpression().trim();

        if (cronText != null && !cronText.isEmpty()) {

            try {
                cron = CronExpression.parse(cronText);

            } catch (IllegalArgumentException e) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid cron expression. Use 6 fields: sec min hour day month weekday. "
                                + e.getMessage()
                );
            }

        } else {
            cronText = null;
        }

        LocalDateTime now = TimeUtil.nowUtc();
        LocalDateTime runAt;

        if (req.scheduledAt() != null) {

            runAt = TimeUtil.fromInstant(req.scheduledAt());

        } else if (req.delaySeconds() != null) {

            runAt = now.plusSeconds(req.delaySeconds());

        } else if (cron != null) {

            runAt = cron.next(now);

            if (runAt == null) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Cron expression never fires"
                );
            }

        } else {
            runAt = now;
        }

        Job job = new Job();

        job.setUserId(userId);
        job.setName(req.name().trim());
        job.setJobType(req.type());
        job.setPayload(payload);
        job.setStatus(JobStatus.PENDING);
        job.setPriority(req.priority() == null ? 5 : req.priority());
        job.setRunAt(runAt);
        job.setCronExpression(cronText);
        job.setAttemptCount(0);
        job.setMaxAttempts(req.maxAttempts() == null ? 3 : req.maxAttempts());
        job.setIdempotencyKey(key);

        return job;
    }

    @Transactional(readOnly = true)
    public Page<Job> list(Long userId, JobStatus status, int page, int size) {

        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "id")
        );

        return status == null
                ? jobs.findByUserId(userId, pageable)
                : jobs.findByUserIdAndStatus(userId, status, pageable);
    }

    @Transactional(readOnly = true)
    public Job get(Long userId, Long jobId) {

        return jobs.findByIdAndUserId(jobId, userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Job not found"
                ));
    }

    @Transactional(readOnly = true)
    public List<JobExecution> executions(Long userId, Long jobId) {

        get(userId, jobId); // Ownership check

        return executions.findByJobIdOrderByStartedAtDesc(jobId);
    }

    /**
     * Returns the generated PDF path after verifying ownership,
     * job type, completion status and successful execution.
     */
    @Transactional(readOnly = true)
    public Path getPdfPath(Long userId, Long jobId) {

        // Verify job ownership
        Job job = get(userId, jobId);

        // Verify job type
        if (job.getJobType() != JobType.GENERATE_PDF) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "This job is not a PDF generation job"
            );
        }

        // Verify job completion
        if (job.getStatus() != JobStatus.COMPLETED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "PDF generation is not completed yet"
            );
        }

        // Find latest successful execution
        JobExecution execution = executions
                .findByJobIdOrderByStartedAtDesc(jobId)
                .stream()
                .filter(e -> e.getStatus() == ExecutionStatus.SUCCESS)
                .findFirst()
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Successful PDF execution not found"
                ));

        try {

            Map<String, String> result = objectMapper.readValue(
                    execution.getResult(),
                    new TypeReference<Map<String, String>>() {}
            );

            String filePath = result.get("filePath");

            if (filePath == null || filePath.isBlank()) {
                throw new ApiException(
                        HttpStatus.NOT_FOUND,
                        "PDF file path not found"
                );
            }

            Path storageRoot = Path.of(pdfStoragePath)
                    .toAbsolutePath()
                    .normalize();

            Path requestedPath = Path.of(filePath)
                    .toAbsolutePath()
                    .normalize();

            // Prevent directory traversal
            if (!requestedPath.startsWith(storageRoot)) {
                throw new ApiException(
                        HttpStatus.NOT_FOUND,
                        "PDF file not found"
                );
            }

            Path realRoot = storageRoot.toRealPath();
            Path realFile = requestedPath.toRealPath();

            // Verify the file remains inside the storage directory
            if (!realFile.startsWith(realRoot)
                    || !Files.isRegularFile(realFile)) {

                throw new ApiException(
                        HttpStatus.NOT_FOUND,
                        "PDF file not found"
                );
            }

            return realFile;

        } catch (IOException | InvalidPathException e) {

            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "Unable to locate generated PDF"
            );
        }
    }

    /**
     * Single atomic UPDATE ... WHERE status='PENDING'.
     * If a worker claims the job first, this updates 0 rows
     * and we report a conflict.
     */
    @Transactional
    public Job cancel(Long userId, Long jobId) {

        int updated = jobs.cancelIfPending(
                jobId,
                userId,
                JobStatus.PENDING,
                JobStatus.CANCELLED,
                TimeUtil.nowUtc()
        );

        Job job = jobs.findByIdAndUserId(jobId, userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Job not found"
                ));

        if (updated == 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Job is " + job.getStatus()
                            + " and can no longer be cancelled"
            );
        }

        return job;
    }
}
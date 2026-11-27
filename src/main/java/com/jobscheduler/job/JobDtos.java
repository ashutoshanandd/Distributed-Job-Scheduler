package com.jobscheduler.job;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jobscheduler.common.TimeUtil;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotBlank;

public final class JobDtos {

    private JobDtos() {}

    /**
     * When should it run?
     * Precedence: scheduledAt > delaySeconds > next cron fire time > now.
     */
    public record CreateJobRequest(
            @NotBlank @Size(max = 150) String name,
            @NotNull JobType type,
            JsonNode payload,
            @Min(1) @Max(10) Integer priority,
            @Min(0) @Max(31536000) Long delaySeconds,
            Instant scheduledAt,
            @Size(max = 100) String cronExpression,
            @Min(1) @Max(10) Integer maxAttempts) {}

    public record JobResponse(
            Long id,
            String name,
            JobType type,
            JobStatus status,
            int priority,
            JsonNode payload,
            Instant runAt,
            String cronExpression,
            int attemptCount,
            int maxAttempts,
            String lockedBy,
            String lastError,
            Instant createdAt,
            Instant updatedAt) {

        private static final ObjectMapper MAPPER = new ObjectMapper();

        public static JobResponse from(Job j) {

            JsonNode payload = null;

            try {
                payload = j.getPayload() == null
                        ? null
                        : MAPPER.readTree(j.getPayload());
            } catch (Exception ignored) {
                // Invalid JSON: return null
            }

            return new JobResponse(
                    j.getId(),
                    j.getName(),
                    j.getJobType(),
                    j.getStatus(),
                    j.getPriority(),
                    payload,
                    TimeUtil.toInstant(j.getRunAt()),
                    j.getCronExpression(),
                    j.getAttemptCount(),
                    j.getMaxAttempts(),
                    j.getLockedBy(),
                    j.getLastError(),
                    TimeUtil.toInstant(j.getCreatedAt()),
                    TimeUtil.toInstant(j.getUpdatedAt())
            );
        }
    }

    public record ExecutionResponse(
            Long id,
            Long jobId,
            int attempt,
            String workerId,
            ExecutionStatus status,
            JsonNode result,
            Instant startedAt,
            Instant finishedAt,
            Long durationMs,
            String errorMessage) {

        private static final ObjectMapper MAPPER = new ObjectMapper();

        public static ExecutionResponse from(JobExecution e) {

            JsonNode result = null;

            try {
                if (e.getResult() != null) {

                    result = MAPPER.readTree(e.getResult());

                    // Hide internal file paths and expose a download URL instead.
                    if (result != null
                            && result.isObject()
                            && result.has("filePath")) {

                        ObjectNode resultObject = (ObjectNode) result;

                        resultObject.remove("filePath");

                        resultObject.put(
                                "downloadUrl",
                                "/api/jobs/" + e.getJobId() + "/download"
                        );
                    }
                }

            } catch (Exception ignored) {
                // Invalid JSON: return null
            }

            return new ExecutionResponse(
                    e.getId(),
                    e.getJobId(),
                    e.getAttempt(),
                    e.getWorkerId(),
                    e.getStatus(),
                    result,
                    TimeUtil.toInstant(e.getStartedAt()),
                    TimeUtil.toInstant(e.getFinishedAt()),
                    e.getDurationMs(),
                    e.getErrorMessage()
            );
        }
    }

    public record PageResponse<T>(
            List<T> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {

        public static <T> PageResponse<T> of(Page<T> p) {
            return new PageResponse<>(
                    p.getContent(),
                    p.getNumber(),
                    p.getSize(),
                    p.getTotalElements(),
                    p.getTotalPages()
            );
        }
    }
}
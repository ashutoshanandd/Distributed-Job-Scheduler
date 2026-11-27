package com.jobscheduler.job;

import java.time.LocalDateTime;

import com.jobscheduler.common.TimeUtil;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "jobs")
@Getter
@Setter
@NoArgsConstructor
public class Job {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "job_type", nullable = false, length = 32)
    private JobType jobType;

    @Column(columnDefinition = "TEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private JobStatus status;

    /** 1 (lowest) .. 10 (highest). */
    @Column(nullable = false)
    private int priority;

    /** When the job becomes eligible to run. */
    @Column(name = "run_at", nullable = false)
    private LocalDateTime runAt;

    /** Spring 6-field cron (sec min hour day month weekday). Null for one-off jobs. */
    @Column(name = "cron_expression", length = 100)
    private String cronExpression;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts;

    @Column(name = "locked_by", length = 100)
    private String lockedBy;

    /** Lease deadline. If a RUNNING job passes this without a heartbeat, the reaper requeues it. */
    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    @Column(name = "idempotency_key", length = 100)
    private String idempotencyKey;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = TimeUtil.nowUtc();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = TimeUtil.nowUtc();
    }
}

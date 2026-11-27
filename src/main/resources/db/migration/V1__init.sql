CREATE TABLE users (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  email         VARCHAR(190) NOT NULL,
  password_hash VARCHAR(100) NOT NULL,
  created_at    DATETIME(3)  NOT NULL,
  CONSTRAINT uk_users_email UNIQUE (email)
) ENGINE=InnoDB;

CREATE TABLE jobs (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id         BIGINT       NOT NULL,
  job_type        VARCHAR(32)  NOT NULL,
  payload         TEXT         NULL,
  status          VARCHAR(16)  NOT NULL,
  priority        INT          NOT NULL DEFAULT 5,
  run_at          DATETIME(3)  NOT NULL,
  cron_expression VARCHAR(100) NULL,
  attempt_count   INT          NOT NULL DEFAULT 0,
  max_attempts    INT          NOT NULL DEFAULT 3,
  locked_by       VARCHAR(100) NULL,
  locked_until    DATETIME(3)  NULL,
  idempotency_key VARCHAR(100) NULL,
  last_error      TEXT         NULL,
  created_at      DATETIME(3)  NOT NULL,
  updated_at      DATETIME(3)  NOT NULL,
  CONSTRAINT fk_jobs_user FOREIGN KEY (user_id) REFERENCES users (id),
  -- NULL keys are allowed many times; a non-NULL key is unique per user
  CONSTRAINT uk_jobs_idempotency UNIQUE (user_id, idempotency_key),
  INDEX idx_jobs_poll (status, run_at, priority),
  INDEX idx_jobs_lease (status, locked_until),
  INDEX idx_jobs_user_status (user_id, status)
) ENGINE=InnoDB;

CREATE TABLE job_executions (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  job_id        BIGINT       NOT NULL,
  attempt       INT          NOT NULL,
  worker_id     VARCHAR(100) NOT NULL,
  status        VARCHAR(16)  NOT NULL,
  started_at    DATETIME(3)  NOT NULL,
  finished_at   DATETIME(3)  NULL,
  duration_ms   BIGINT       NULL,
  error_message TEXT         NULL,
  CONSTRAINT fk_exec_job FOREIGN KEY (job_id) REFERENCES jobs (id) ON DELETE CASCADE,
  INDEX idx_exec_job (job_id, started_at),
  INDEX idx_exec_status (status, started_at)
) ENGINE=InnoDB;

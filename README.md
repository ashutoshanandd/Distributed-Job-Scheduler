# Distributed Job Scheduling System

A background job platform (think a small Celery / Quartz) built with Java 17, Spring Boot 3, MySQL, Redis and Docker.
Users submit jobs through a JWT-secured REST API; any number of identical app instances act as **competing workers**
that execute them asynchronously, with retries, priorities, recurring schedules, crash recovery and a monitoring API.

## Architecture

```
            +------------------+            +------------------------------+
  client -> |  REST API (JWT)  | -- INSERT->|  MySQL: users, jobs,         |
            +------------------+            |         job_executions       |
                                            +------------------------------+
   every instance (app1, app2, ...) also runs:        ^   ^
   +-----------------------------------------+        |   | SELECT ... FOR UPDATE SKIP LOCKED
   | JobWorker  poll -> claim -> thread pool |--------+   | (atomic claim + lease)
   | Heartbeat  extends lease of running jobs|------------+
   | LeaseReaper requeues jobs of dead workers|
   +--------------------+--------------------+
                        | SET NX PX (secondary guard)
                     Redis
```

## Run it

```bash
docker compose up --build
# app1 -> http://localhost:8080   app2 -> http://localhost:8081   (same DB, same queue)
```

Without Docker: start MySQL 8 and Redis locally, then `mvn spring-boot:run` (defaults in `application.yml`).
**Requires MySQL 8.0.1+** (`SKIP LOCKED`).

## Try it

```bash
BASE=http://localhost:8080
TOKEN=$(curl -s -X POST $BASE/api/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"me@example.com","password":"password123"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')
AUTH="Authorization: Bearer $TOKEN"

# immediate job
curl -X POST $BASE/api/jobs -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"type":"SEND_EMAIL","priority":8,"payload":{"to":"a@b.com"}}'

# delayed job (30s), with idempotency key (send twice -> only one job)
curl -X POST $BASE/api/jobs -H "$AUTH" -H 'Idempotency-Key: order-42-invoice' -H 'Content-Type: application/json' \
  -d '{"type":"GENERATE_PDF","delaySeconds":30}'

# recurring job: every 10 seconds (6-field cron: sec min hour day month weekday)
curl -X POST $BASE/api/jobs -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"type":"GENERATE_REPORT","cronExpression":"*/10 * * * * *"}'

# failing job: fails twice, succeeds on attempt 3 (watch retries with backoff in /executions)
curl -X POST $BASE/api/jobs -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"type":"PROCESS_PAYMENT","maxAttempts":3,"payload":{"failTimes":2}}'

# always fails -> retried, then DEAD
curl -X POST $BASE/api/jobs -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"type":"PROCESS_PAYMENT","maxAttempts":3,"payload":{"failTimes":99}}'
```

## API

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/auth/register`, `/api/auth/login` | Get a JWT |
| POST | `/api/jobs` | Submit a job (`Idempotency-Key` header optional). 201 new, 200 if key already used |
| GET | `/api/jobs?status=&page=&size=` | List my jobs |
| GET | `/api/jobs/{id}` | Job details |
| GET | `/api/jobs/{id}/executions` | Execution history (every attempt, which worker, error, duration) |
| POST | `/api/jobs/{id}/cancel` | Cancel (only while `PENDING`; 409 otherwise) |
| GET | `/api/dashboard/summary` | Jobs by status, executions by status, success rate, avg duration |
| GET | `/api/dashboard/recent-failures` | Latest failed / lost executions |
| GET | `/api/dashboard/upcoming` | Next jobs due |

Create-job fields: `type` (SEND_EMAIL, GENERATE_PDF, PROCESS_PAYMENT, GENERATE_REPORT), `payload` (any JSON),
`priority` 1-10 (higher first, default 5), `delaySeconds` / `scheduledAt` (ISO-8601 UTC), `cronExpression`, `maxAttempts` (default 3).

## Job lifecycle

```
PENDING --claim--> RUNNING --success--> COMPLETED         (one-off)
   ^                  |  \--success--> PENDING (next cron time)   (recurring)
   |                  |--failure, attempts left--> PENDING (run_at = now + backoff)
   |                  |--failure, no attempts left--> DEAD   (recurring: skip to next occurrence)
   +---reaper--------/ lease expired (worker crashed)
PENDING --cancel--> CANCELLED
```

## How each hard problem is solved (and where to read the code)

| Question | Answer | Code |
|---|---|---|
| Two workers, same job? | One transaction does `SELECT ... FOR UPDATE SKIP LOCKED`, then marks rows `RUNNING` with a lease. A row locked by another worker is skipped, not waited on. | `JobRepository.lockDueJobIds`, `JobClaimService` |
| Redis role? | Secondary best-effort lock (`SET NX PX` + Lua compare-and-delete). DB stays the source of truth; fails open if Redis is down. | `RedisLockService`, `JobWorker.run` |
| Worker crashes mid-job? | Lease (`locked_until`) + heartbeat. Reaper requeues expired leases; stale results from a presumed-dead worker are ignored (ownership check under row lock). | `JobWorker.heartbeat`, `LeaseReaper`, `JobLifecycleService.onLeaseExpired/lockOwnedJob` |
| Failed jobs / retries? | `attempt_count`, `max_attempts`; exponential backoff with jitter (`base * 2^(n-1)`, capped); `DEAD` is the dead-letter state. | `JobLifecycleService.applyFailure/backoff` |
| Concurrent execution? | Bounded `ThreadPoolExecutor`; a worker claims only as many jobs as it has free threads (back-pressure); graceful shutdown drains running jobs. | `JobWorker` |
| Recurring jobs? | Cron stored in the row; after each run, next fire time is computed with Spring's `CronExpression` and the same row goes back to `PENDING`. State lives in the DB, so any instance can run it and restarts lose nothing. | `JobLifecycleService.scheduleNextOrComplete` |
| Priority? | `ORDER BY priority DESC, run_at ASC` in the claim query. | `JobRepository.lockDueJobIds` |
| Cancel race? | One atomic `UPDATE ... WHERE status='PENDING'`; 0 rows updated means a worker got there first -> 409. | `JobService.cancel` |
| Duplicate submissions? | Client `Idempotency-Key` + `UNIQUE(user_id, idempotency_key)`; race loser returns the winner's job. | `JobService.submit`, `V1__init.sql` |

## Verify it yourself (good for the resume and interviews)

1. **No duplicates under load:** `./scripts/load-test.sh 500`, then run `scripts/verify-no-duplicates.sql` against MySQL
   (`localhost:3307`, user `root`, password `root`, db `jobscheduler`). Both checks return zero rows; the last query shows
   work split across `worker-1` and `worker-2`.
2. **Crash recovery:** submit a `GENERATE_REPORT` job, then `docker compose kill app1` while it runs. After the 30 s lease
   expires, `app2`'s reaper requeues it; `/api/jobs/{id}/executions` shows the first attempt as `LOST`.
3. **Retries:** submit the `failTimes` jobs above and read their execution history.

## Design notes and known limitations

- **Delivery is at-least-once.** A job can run twice if a worker dies after finishing but before recording the result.
  Real handlers should be idempotent (e.g. use the job id as the payment reference).
- All instances compare timestamps from their own clocks (UTC). Keep hosts NTP-synced; large skew shifts when jobs fire.
- The poll query orders by priority after filtering by `run_at`, so MySQL does a small sort over due rows. Fine at this scale;
  at very large queue depth you would shard by priority or use per-priority queues.
- Dashboard endpoints are per-user. An admin role (see all users' jobs) is a natural extension.
- Handlers in `worker/handlers` are simulations (sleep). Implement `JobHandler` to add real work.
- Not included yet: integration tests (Testcontainers MySQL + Redis would be the next step), rate limiting, metrics.

-- Run after a load test of ONE-OFF jobs (no cron). Both queries must return zero rows.

-- 1) Any job that ran successfully more than once?
SELECT job_id, COUNT(*) AS successful_runs
FROM job_executions
WHERE status = 'SUCCESS'
GROUP BY job_id
HAVING COUNT(*) > 1;

-- 2) Any job attempt number executed twice?
SELECT job_id, attempt, COUNT(*) AS times
FROM job_executions
GROUP BY job_id, attempt
HAVING COUNT(*) > 1;

-- Bonus: how work was spread across workers
SELECT worker_id, COUNT(*) AS executions FROM job_executions GROUP BY worker_id;

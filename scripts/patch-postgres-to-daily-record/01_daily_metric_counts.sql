-- One-off: roll hourly metrics.metric_counts up into one row per (document_id, metric_type, UTC day),
-- and reshape the table: counted_from is renamed counted_on, counted_until is dropped.
-- Run with metrics OFF (nothing reading or writing metric_counts), in psql, from this directory:
--     \i 01_daily_metric_counts.sql        or        psql -X -f 01_daily_metric_counts.sql
--
-- Day = UTC day of counted_until. Hourly counted_until was exclusive, so a window ending exactly at
-- 00:00:00 belongs to the day before; a window crossing midnight belongs to the later day.
-- Daily row: counted_on = 00:00:00 UTC of that day.
--
-- Built for a large table: rebuild, not row-by-row DELETE.
--   aggregate into a temp table -> TRUNCATE -> drop secondary indexes -> reshape columns
--   -> bulk INSERT -> build indexes.
-- TRUNCATE leaves no dead rows, and building indexes once after the load is far faster than
-- maintaining them during it. Dropping and renaming columns of an empty table is catalog-only.
--
-- One transaction: on any error, or if the session is lost, PostgreSQL rolls back and is unchanged.
-- Safe to rerun, on any of these shapes:
--   * hourly rows (counted_from, counted_until)                     -> rolled up and reshaped
--   * daily rows from the earlier version of this script (both columns) -> reshaped
--   * already reshaped (counted_on only)                            -> rebuilds the same rows
-- It creates exactly what V2__daily_metric_counts.sql creates, so V2 is then a no-op. If an earlier
-- V2 was already recorded in flyway_schema_history, that row is removed so the new V2 is recorded
-- instead of failing Flyway's checksum validation.
\set ON_ERROR_STOP on
\timing on
BEGIN;
SET LOCAL search_path = metrics;
SET LOCAL statement_timeout = 0;          -- no limit on any statement
SET LOCAL lock_timeout = '30s';           -- but do not queue forever behind a forgotten writer
SET LOCAL work_mem = '64MB';             -- GROUP BY in memory rather than on disk
SET LOCAL maintenance_work_mem = '256MB';   -- index builds

\echo '--- Before: rows and total amount per metric type'
SELECT metric_type, count(*) AS row_count, sum(amount) AS amount
FROM metric_counts GROUP BY metric_type ORDER BY metric_type;

-- ACCESS EXCLUSIVE: blocks reads too, until COMMIT. Fine because metrics are off; if anything is
-- still using the table, this fails after 30s instead of stalling it.
LOCK TABLE metric_counts IN ACCESS EXCLUSIVE MODE;

CREATE TEMP TABLE before_totals ON COMMIT DROP AS
    SELECT document_id, metric_type, sum(amount) AS amount
    FROM metric_counts
    GROUP BY document_id, metric_type;

-- The day of each row depends on which shape the table is in, so pick the query by its columns.
-- PL/pgSQL only plans the branch it runs, so the other branch's missing column is not an error.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = 'metrics' AND table_name = 'metric_counts'
                 AND column_name = 'counted_until') THEN
        CREATE TEMP TABLE daily ON COMMIT DROP AS
            SELECT document_id,
                   metric_type,
                   date_trunc('day', counted_until - interval '1 microsecond', 'UTC') AS counted_on,
                   sum(amount) AS amount
            FROM metric_counts
            GROUP BY 1, 2, 3;
    ELSE
        CREATE TEMP TABLE daily ON COMMIT DROP AS
            SELECT document_id,
                   metric_type,
                   date_trunc('day', counted_on, 'UTC') AS counted_on,
                   sum(amount) AS amount
            FROM metric_counts
            GROUP BY 1, 2, 3;
    END IF;
END $$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM daily WHERE amount > 2147483647) THEN
        RAISE EXCEPTION 'A daily amount exceeds the integer range; aborting';
    END IF;
END $$;

TRUNCATE metric_counts;

DROP INDEX IF EXISTS idx_metric_counts_document_type;
DROP INDEX IF EXISTS idx_metric_counts_counted_from;
DROP INDEX IF EXISTS idx_metric_counts_counted_on;
DROP INDEX IF EXISTS ux_metric_counts_document_type_day;

ALTER TABLE metric_counts DROP COLUMN IF EXISTS counted_until;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = 'metrics' AND table_name = 'metric_counts'
                 AND column_name = 'counted_from') THEN
        ALTER TABLE metric_counts RENAME COLUMN counted_from TO counted_on;
    END IF;
END $$;

INSERT INTO metric_counts (document_id, metric_type, counted_on, amount)
SELECT document_id,
       metric_type,
       counted_on,
       amount::integer
FROM daily
ORDER BY document_id, metric_type, counted_on;

CREATE UNIQUE INDEX ux_metric_counts_document_type_day
    ON metric_counts (document_id, metric_type, counted_on)
    INCLUDE (amount);

CREATE INDEX idx_metric_counts_counted_on
    ON metric_counts (counted_on)
    INCLUDE (document_id, metric_type, amount);

-- Nothing lost or double-counted; any mismatch aborts and rolls everything back.
DO $$
DECLARE
    mismatches bigint;
BEGIN
    SELECT count(*) INTO mismatches
    FROM before_totals b
    FULL JOIN (SELECT document_id, metric_type, sum(amount) AS amount
               FROM metric_counts
               GROUP BY document_id, metric_type) a
      USING (document_id, metric_type)
    WHERE b.amount IS DISTINCT FROM a.amount;
    IF mismatches > 0 THEN
        RAISE EXCEPTION 'Daily roll-up changed % (document, metric) totals; aborting', mismatches;
    END IF;
END $$;

COMMENT ON COLUMN metric_counts.counted_on IS 'The UTC day the amount was counted in, as 00:00:00 UTC';

-- An earlier V2 recorded here has a different checksum from the new V2, and Flyway would refuse to
-- start metrics. Remove it: the new V2 is a no-op on this table and records itself on next startup.
DO $$
BEGIN
    IF to_regclass('metrics.flyway_schema_history') IS NOT NULL THEN
        DELETE FROM flyway_schema_history WHERE version = '2';
    END IF;
END $$;

\echo '--- After: rows and total amount per metric type'
SELECT metric_type, count(*) AS row_count, sum(amount) AS amount
FROM metric_counts GROUP BY metric_type ORDER BY metric_type;

\echo '--- Columns of metric_counts (expect: id, document_id, metric_type, counted_on, amount)'
SELECT column_name FROM information_schema.columns
WHERE table_schema = 'metrics' AND table_name = 'metric_counts' ORDER BY ordinal_position;

\echo '--- Indexes on metric_counts (expect 3: idx_...counted_on, metric_counts_pkey, ux_...day)'
SELECT indexname FROM pg_indexes
WHERE schemaname = 'metrics' AND tablename = 'metric_counts' ORDER BY 1;

COMMIT;

ANALYZE metrics.metric_counts;

-- Daily metric_counts: one row per (document_id, metric_type, UTC day), keyed by counted_on.
--
-- Shape after V2:
--   counted_from  -> renamed counted_on: 00:00:00 UTC of the day the amount was counted in
--   counted_until -> dropped: it was always counted_on + 1 day - 1 ms, so it held nothing new
--
-- SCHEMA ONLY. The data roll-up is a one-off that is run by hand BEFORE this release is deployed:
-- scripts/patch-postgres-to-daily-record/01_daily_metric_counts.sql (see README.md). That script also
-- reshapes the table as below. It is not done here because this migration runs on the app's pool (10s
-- socket timeout), during pod startup, holding the schema lock; a large rewrite does not belong there.
--
-- So this migration is O(1) on any database:
--   * patched database  -> already reshaped by the script: every statement below is a no-op
--   * empty database (tests, fresh install) -> reshapes the empty table and creates the indexes
--   * unpatched database with data -> refuses, and Flyway rolls it back; the app keeps counts in memory
--     and retries on the next sync, which succeeds once the script has been run.
--
-- Indexes after V2 (plus the primary key):
--   ux_metric_counts_document_type_day (document_id, metric_type, counted_on) INCLUDE (amount)
--       unique: ON CONFLICT target of the hourly upsert, and index-only per-document totals
--   idx_metric_counts_counted_on (counted_on) INCLUDE (document_id, metric_type, amount)
--       date-range report; replaces V1's idx_metric_counts_counted_from
--   idx_metric_counts_document_type (V1) is dropped: replaced by the unique index

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema()
                 AND table_name   = 'metric_counts'
                 AND column_name  = 'counted_until')
       AND EXISTS (SELECT 1 FROM metric_counts LIMIT 1) THEN
        RAISE EXCEPTION 'metric_counts still holds hourly rows: run 01_daily_metric_counts.sql first';
    END IF;
END $$;

DROP INDEX IF EXISTS idx_metric_counts_document_type;
DROP INDEX IF EXISTS idx_metric_counts_counted_from;

ALTER TABLE metric_counts DROP COLUMN IF EXISTS counted_until;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema()
                 AND table_name   = 'metric_counts'
                 AND column_name  = 'counted_from') THEN
        ALTER TABLE metric_counts RENAME COLUMN counted_from TO counted_on;
    END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS ux_metric_counts_document_type_day
    ON metric_counts (document_id, metric_type, counted_on)
    INCLUDE (amount);

CREATE INDEX IF NOT EXISTS idx_metric_counts_counted_on
    ON metric_counts (counted_on)
    INCLUDE (document_id, metric_type, amount);

COMMENT ON COLUMN metric_counts.counted_on IS 'The UTC day the amount was counted in, as 00:00:00 UTC';

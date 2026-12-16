-- Daily metric_counts. Rationale and the by-hand data patch: scripts/patch-postgres-to-daily-record/README.md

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

# Metrics patch: hourly to daily counts

One-off patch that rolls up the hourly rows in `metrics.metric_counts` into one row per document, metric type and
UTC day, and reshapes the table to match:

| Column | Change |
|---|---|
| `counted_from` | **renamed** `counted_on`: `00:00:00` UTC of the day the amount was counted in |
| `counted_until` | **dropped**: on a daily row it is always `counted_on + 1 day - 1 ms`, so it holds nothing new |

The new catalogue code adds each hourly count to the day's row.

The day is taken from the hourly `counted_until`. A window that crosses midnight counts for the later day. A window ending
exactly at `00:00:00` counts for the day before, because the hourly `counted_until` was exclusive.

The data is patched **by hand** with `scripts/patch-postgres-to-daily-record/01_daily_metric_counts.sql`, not by Flyway. The table is large, and Flyway
runs inside the app (10s socket timeout, during pod startup). Flyway's `V2__daily_metric_counts.sql` makes the same
schema changes, but on a patched database they are all no-ops, so it only checks that this script has been run and
records version 2. It takes no time on any size of table.

The script is safe to run on any of these: hourly rows, daily rows from the earlier version of this patch (still
with `counted_from` and `counted_until`), or an already reshaped table. It does not touch
`metrics.flyway_schema_history`.

Indexes after the patch:

| Index | Change | Used by |
|---|---|---|
| `ux_metric_counts_document_type_day` `(document_id, metric_type, counted_on) INCLUDE (amount)` | **added**, unique | the new code's upsert; record page totals |
| `idx_metric_counts_document_type` | **dropped** (replaced by the unique index) | — |
| `idx_metric_counts_counted_from` | **dropped** (replaced by `idx_metric_counts_counted_on`) | — |
| `idx_metric_counts_counted_on` `(counted_on) INCLUDE (document_id, metric_type, amount)` | **added** | date-range report |

## 0. Check the cluster

The `eidc` namespace exists on both staging and production, so every `kubectl` command below names the
production context explicitly with `--context rke2-prod-cluster`. Confirm that context exists and reaches the
right cluster before starting:

```bash
kubectl config get-contexts rke2-prod-cluster
kubectl --context rke2-prod-cluster -n eidc get pod catalogue-db-0
```

To patch staging instead, replace `rke2-prod-cluster` with the staging context in every command.

## Timing

**Patch while metrics are off: after the catalogue is running without the `metrics` profile, and before the new
image is deployed.**

Views and downloads made between step 2 and step 6 are not counted. Nothing is half-written or counted twice;
those hits are just not recorded. Pages show no counters during that time.

## 1. Rehearse on a copy (do this first)

Restore last night's backup (or a fresh `pg_dump`) into a scratch database and run the script against it
(step 5). Note:

- the total time printed by `\timing`, which is roughly how long metrics will be off in production;
- that `COMMIT` is shown and the totals match.

Check free disk space on the Postgres volume. During the patch it needs about **twice the current size of
`metric_counts`** (temporary copy plus the new rows), freed again after `COMMIT`:

```sql
SELECT pg_size_pretty(pg_total_relation_size('metrics.metric_counts'));
```

## 2. Turn metrics off

Remove `metrics` from the catalogue's active Spring profiles and redeploy with the **current** image.

When the old pod stops, it writes its in-memory hourly counts to Postgres. Check its log for one of these:

```
Shutdown: metric counts flushed
Shutdown: nothing to flush
```

If the log shows `flush incomplete` or `not flushed and are lost`, the old pod's last counts were not written.
The patch is still safe to run, but those counts are gone.

Confirm nothing is writing. Run this twice, a few minutes apart; the number must not change:

```bash
kubectl --context rke2-prod-cluster -n eidc exec catalogue-db-0 -- psql -U catalogue -d catalogue -c "SELECT max(id) FROM metrics.metric_counts;"
```

## 3. Back up

```bash
kubectl --context rke2-prod-cluster -n eidc exec catalogue-db-0 -- pg_dump -U catalogue -d catalogue -n metrics -Fc > metrics_pre_daily.dump
ls -l metrics_pre_daily.dump
```

Check that the file is not empty. The hourly rows cannot be rebuilt from the daily rows, so this dump is the only
way back.

## 4. Copy the script to the Postgres pod

```bash
kubectl --context rke2-prod-cluster -n eidc exec catalogue-db-0 -c postgres -- mkdir -p /tmp/migration
kubectl --context rke2-prod-cluster -n eidc cp 01_daily_metric_counts.sql catalogue-db-0:/tmp/migration/01_daily_metric_counts.sql -c postgres
```

## 5. PostgreSQL: patch

The patch can run for a long time, so run it **inside the pod, in the background**. If it ran in an interactive
`kubectl exec` session and that session dropped, Postgres would roll everything back.

```bash
kubectl --context rke2-prod-cluster -n eidc exec catalogue-db-0 -- sh -c \
  'cd /tmp/migration && nohup psql -X -U catalogue -d catalogue -f 01_daily_metric_counts.sql > patch.log 2>&1 &'
```

Follow progress:

```bash
kubectl --context rke2-prod-cluster -n eidc exec catalogue-db-0 -- tail -f /tmp/migration/patch.log
```

It has finished when the log ends with `ANALYZE` (success) or an `ERROR` line (rolled back, nothing changed).

For a small table you can instead log in (`kubectl --context rke2-prod-cluster -n eidc exec -it catalogue-db-0 -- psql -U catalogue -d catalogue`)
and run `\cd /tmp/migration` then `\i 01_daily_metric_counts.sql`.

## 6. Verify the result

Example `patch.log` (your numbers and times will differ):

```
BEGIN
SET
SET
SET
SET
SET
--- Before: rows and total amount per metric type
 metric_type | row_count |  amount
-------------+-----------+---------
 download    |    410000 |  520000
 view        |   9800000 | 12600000
(2 rows)

Time: 4100.000 ms
LOCK TABLE
SELECT 52000          -- (document, metric type) totals saved for the check
SELECT 640000         -- daily rows built
DO                    -- no daily amount too large for an integer
TRUNCATE TABLE        -- hourly rows removed
DROP INDEX
DROP INDEX
DROP INDEX
DROP INDEX            -- (a NOTICE "does not exist, skipping" is normal here)
ALTER TABLE           -- counted_until dropped
DO                    -- counted_from renamed counted_on
INSERT 0 640000       -- daily rows inserted
CREATE INDEX          -- ux_metric_counts_document_type_day
CREATE INDEX          -- idx_metric_counts_counted_on
DO                    -- totals check passed: every document's view and download totals are unchanged
COMMENT
--- After: rows and total amount per metric type
 metric_type | row_count |  amount
-------------+-----------+---------
 download    |     38000 |  520000
 view        |    602000 | 12600000
(2 rows)

--- Columns of metric_counts (expect: id, document_id, metric_type, counted_on, amount)
 column_name
-------------
 id
 document_id
 metric_type
 counted_on
 amount
(5 rows)

--- Indexes on metric_counts (expect 3: idx_...counted_on, metric_counts_pkey, ux_...day)
             indexname
------------------------------------
 idx_metric_counts_counted_on
 metric_counts_pkey
 ux_metric_counts_document_type_day
(3 rows)

COMMIT
ANALYZE
```

Check:

- `amount` is identical **before** and **after** for both `view` and `download`.
- `row_count` **after** is the same as or lower than **before**.
- The five columns above are listed: no `counted_from` or `counted_until`.
- Exactly the three indexes above are listed.
- `COMMIT` is shown. If it isn't, nothing was saved. Fix the error and run step 5 again.

If the log shows `canceling statement due to lock timeout`, something was still using the table. Go back to step 2,
check that the metrics profile is off, then run step 5 again.

The `0` in `INSERT 0 n` is a legacy OID field and is always 0. `n` is the row count.

## 7. Deploy the new catalogue with metrics on

Deploy the new image with `metrics` back in the active profiles (one rollout).

When the new pod starts, Flyway runs `V2__daily_metric_counts.sql`. It finds the table already reshaped, so it
only records version 2. The pod becomes Ready straight away.

If the script was **not** run, V2 stops with `metric_counts still holds hourly rows: run
01_daily_metric_counts.sql first` and changes nothing. The pod still starts, and pages show correct totals
from the hourly rows. New counts are held in memory only and will be lost. Turn metrics off (step 2), run steps 3–6,
then deploy this step again.

Check:

```sql
SELECT version, success FROM metrics.flyway_schema_history ORDER BY installed_rank;
-- expect: 1 | t
--         2 | t
```

After the first hourly sync (up to one hour after the pod starts), check that new counts are going into daily
rows:

```sql
SELECT metric_type, counted_on, sum(amount)
FROM metrics.metric_counts
WHERE counted_on = date_trunc('day', now(), 'UTC')
GROUP BY 1, 2;
-- today's totals, growing after each hourly sync
```

## 8. Clean up

```bash
kubectl --context rke2-prod-cluster -n eidc exec catalogue-db-0 -c postgres -- rm -rf /tmp/migration
```

Keep `metrics_pre_daily.dump` until the release is settled. Do not commit `*.dump` to the repository.

## Rollback

- **Before `COMMIT` in step 5:** stop it with `SELECT pg_cancel_backend(pid) FROM pg_stat_activity WHERE query LIKE
  '%metric_counts%' AND pid <> pg_backend_pid();`. Postgres rolls back; nothing has changed.
- **After step 5:** the current image can no longer write to the table, because it inserts `counted_from` and
  `counted_until`, which are gone. Its hourly writes would fail and those counts would be lost. Restoring the dump
  is the only way back to the hourly table (this loses every count since step 2):

  ```bash
  kubectl --context rke2-prod-cluster -n eidc exec -i catalogue-db-0 -- pg_restore -U catalogue -d catalogue --clean --if-exists -n metrics < metrics_pre_daily.dump
  ```

- **After step 7:** restore the dump as above, then redeploy the previous image. This loses every count since
  step 2.

## Notes

- The patch runs in a single transaction: on any error, a cancel or a lost session, PostgreSQL is left unchanged and
  the patch is safe to rerun.
- Rerunning on already-daily data rebuilds the same rows and indexes; totals are unchanged.
- It takes an exclusive lock on `metric_counts` until `COMMIT`. Nothing uses the table while metrics are off, so
  this blocks nobody. If something does, the script gives up after 30 s instead of waiting.
- `documents` (titles and record types) is not touched.
- The report keeps days with `counted_on >= start` and `counted_on < end`, where `end` is the midnight after the
  To date, so the To day is included. Hourly rows that crossed midnight are now counted in the day they ended.
- `counted_on` is a `timestamptz`, so psql shows it in the session time zone: `2026-07-01 01:00:00+01` in summer is
  `2026-07-01 00:00:00` UTC. Run `SET TIME ZONE 'UTC';` first to see the UTC day.
- Record pages may take up to 10 minutes (cache expiry) to show new counts after step 7.

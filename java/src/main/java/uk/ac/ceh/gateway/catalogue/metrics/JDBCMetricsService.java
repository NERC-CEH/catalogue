package uk.ac.ceh.gateway.catalogue.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ArgumentPreparedStatementSetter;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.RowMapperResultSetExtractor;
import org.jspecify.annotations.NonNull;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import uk.ac.ceh.gateway.catalogue.repository.DocumentRepositoryException;
import uk.ac.ceh.gateway.catalogue.model.MetadataDocument;
import uk.ac.ceh.gateway.catalogue.repository.DocumentRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import javax.sql.DataSource;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Counts views and downloads in memory and writes them hourly to the {@code metrics} schema of the
 * PostgreSQL {@code catalogue} database ({@code metrics.database.engine=postgres}).
 */
@Profile("metrics")
@ConditionalOnProperty(name = "metrics.database.engine", havingValue = "postgres")
@Slf4j
@Service
public class JDBCMetricsService implements MetricsService, ApplicationListener<ApplicationReadyEvent> {
    @NonNull private final Map<String, Set<String>> viewed;
    @NonNull private final Map<String, Set<String>> downloaded;
    @NonNull private final JdbcTemplate jdbcTemplate;
    @NonNull private final Flyway flyway;
    private volatile long lastRun;
    private final Clock clock;
    private final DocumentRepository documentRepository;

    private volatile boolean schemaReady;
    private volatile boolean schemaInvalid;
    private final Object schemaLock = new Object();

    private final ReentrantLock syncLock = new ReentrantLock();
    private volatile long shutdownFlushTimeoutMillis;
    private volatile long lastSuccessfulSync;
    private final MeterRegistry meterRegistry;

    public static final String SCHEMA = "metrics";
    public static final String MIGRATIONS = "classpath:db/metrics";

    private static final java.util.regex.Pattern UUID_PATTERN =
        java.util.regex.Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private static final String UPSERT_DOCUMENT = """
        INSERT INTO metrics.documents (document_id, doc_title, record_type)
        VALUES (?, ?, ?)
        ON CONFLICT (document_id) DO UPDATE SET
            doc_title   = coalesce(EXCLUDED.doc_title, documents.doc_title),
            record_type = coalesce(EXCLUDED.record_type, documents.record_type),
            removed_at  = CASE WHEN EXCLUDED.doc_title IS NULL THEN documents.removed_at END
        """;
    /**
     * One row per document, metric type and UTC day. The hourly sync adds its count to that day's row;
     * concurrent writers are serialised by the row lock taken by ON CONFLICT, so no increment is lost.
     * The conflict target is the unique index ux_metric_counts_document_type_day: created by
     * 01_daily_metric_counts.sql on existing data, or by V2__daily_metric_counts.sql on an empty table.
     */
    private static final String INSERT_COUNT = """
        INSERT INTO metrics.metric_counts (document_id, metric_type, counted_on, amount)
        VALUES (?, ?, ?, ?)
        ON CONFLICT (document_id, metric_type, counted_on)
        DO UPDATE SET amount = metric_counts.amount + EXCLUDED.amount
        """;
    static final String TOTAL_STATEMENT =
        "SELECT coalesce(sum(amount), 0) FROM metrics.metric_counts WHERE document_id = ? AND metric_type = ?";
    private static final String HAS_METRICS_STATEMENT =
        "SELECT EXISTS (SELECT 1 FROM metrics.metric_counts WHERE document_id = ?)";
    private static final String DELETE_COUNTS = "DELETE FROM metrics.metric_counts WHERE document_id = ?";
    private static final String DELETE_DOCUMENT = "DELETE FROM metrics.documents WHERE document_id = ?";
    private static final String DOCUMENTS_QUERY =
        "SELECT document_id::text FROM metrics.documents WHERE removed_at IS NULL ORDER BY document_id";
    private static final String MARK_REMOVED =
        "UPDATE metrics.documents SET removed_at = now() WHERE document_id = ? AND removed_at IS NULL";
    private static final String UPDATE_STATEMENT =
        "UPDATE metrics.documents SET doc_title = ?, record_type = ? WHERE document_id = ? AND (doc_title, record_type) IS DISTINCT FROM (?, ?)";
    private static final String VIEW = "view";
    private static final String DOWNLOAD = "download";
    private static final String WRITTEN = "written";
    private static final String FAILED = "failed";
    /** Cheap round trip proving the database is reachable when a sync had nothing to write. */
    private static final String PING = "SELECT 1";

    /**
     * How long the report query may run before PostgreSQL cancels it. The pool's socketTimeout (10s,
     * application-metrics.properties) is for the record-page lookups, which must give up quickly; the
     * report sums a year of counts and, with a cold cache, has been seen to take about 17s. It is
     * admin-only, and the page shows it is loading, so it can wait longer.
     */
    static final Duration REPORT_QUERY_TIMEOUT = Duration.ofSeconds(60);
    /**
     * The report connection's network timeout while the report runs, above the query timeout so that a
     * slow query is cancelled by PostgreSQL (leaving the connection usable) and this only catches a
     * dead network. The connection's own timeout is put back afterwards.
     */
    static final Duration REPORT_NETWORK_TIMEOUT = REPORT_QUERY_TIMEOUT.plusSeconds(10);

    /**
     * Separate caches per count, not one shared cache: {@link #totalViews} and {@link #totalDownloads}
     * take the same single {@code String} argument, so under the default key generator a shared cache
     * would give them the same key and one would serve the other's number.
     */
    public static final String VIEW_TOTALS_CACHE = "metrics-view-totals";
    public static final String DOWNLOAD_TOTALS_CACHE = "metrics-download-totals";

    @Autowired
    public JDBCMetricsService(@NonNull DataSource dataSource,
                              DocumentRepository documentRepository,
                              @NonNull MeterRegistry meterRegistry) {
        this(dataSource, documentRepository, Clock.systemUTC(), meterRegistry);
    }

    /** For tests, which need to control the window timestamps and read the monitoring values. */
    JDBCMetricsService(@NonNull DataSource dataSource,
                       DocumentRepository documentRepository,
                       @NonNull Clock clock,
                       @NonNull MeterRegistry meterRegistry) {
        log.info("Creating");
        this.meterRegistry = meterRegistry;
        this.clock = clock;
        this.lastRun = clock.instant().getEpochSecond();
        this.documentRepository = documentRepository;
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.flyway = flyway(dataSource).load();
        this.viewed = Collections.synchronizedMap(new HashMap<>());
        this.downloaded = Collections.synchronizedMap(new HashMap<>());
        registerMonitoring();
    }

    /**
     * Prometheus: catalogue_metrics_schema_ready, catalogue_metrics_last_successful_sync_seconds and
     * catalogue_metrics_records_total.
     * <p>
     * {@code schema.ready} only ever goes from 0 to 1: once the schema is migrated it is not re-checked, so
     * it stays 1 for the life of the pod even if PostgreSQL goes away. It is NOT a reachability signal; alert
     * on database unreachability with HikariCP's pool metrics ({@code hikaricp_connections_timeout_total},
     * {@code hikaricp_connections_pending}/{@code _active}) or a stale {@code last.successful.sync}.
     */
    private void registerMonitoring() {
        Gauge.builder("catalogue.metrics.schema.ready", this, s -> s.schemaReady ? 1 : 0)
            .description("1 once the metrics schema has been migrated since startup; does not track reachability")
            .register(meterRegistry);
        Gauge.builder("catalogue.metrics.last.successful.sync", this, s -> s.lastSuccessfulSync)
            .description("Epoch seconds of the last hourly sync that reached the database; 0 before the first")
            .baseUnit("seconds")
            .register(meterRegistry);
        // Registered at 0 up front so every series exists from startup: increase()/rate() need an earlier
        // sample, so a counter created by its first increment would hide that first failure (or write).
        for (val type : List.of(VIEW, DOWNLOAD)) {
            for (val result : List.of(WRITTEN, FAILED)) {
                recordsCounter(type, result);
            }
        }
    }

    private Counter recordsCounter(String metricType, String result) {
        return meterRegistry.counter("catalogue.metrics.records", "type", metricType, "result", result);
    }

    /** Prometheus: catalogue_metrics_records_total{type, result="written"|"failed"}. */
    private void countRecord(String metricType, String result) {
        recordsCounter(metricType, result).increment();
    }

    static FluentConfiguration flyway(DataSource dataSource) {
        return Flyway.configure()
            .dataSource(dataSource)
            .schemas(SCHEMA)
            .defaultSchema(SCHEMA)
            .createSchemas(true)
            .locations(MIGRATIONS)
            .failOnMissingLocations(true);
    }

    @Autowired
    void setShutdownFlushTimeoutMillis(@Value("${metrics.shutdown-flush.timeout-millis}") long millis) {
        if (millis <= 0) {
            throw new IllegalArgumentException("metrics.shutdown-flush.timeout-millis must be positive, was " + millis);
        }
        this.shutdownFlushTimeoutMillis = millis;
    }

    @Override
    public void onApplicationEvent(@NonNull ApplicationReadyEvent event) {
        initialiseSchemaOnStartup();
    }

    public void initialiseSchemaOnStartup() {
        ensureSchema();
    }

    public boolean ensureSchema() {
        if (schemaReady) {
            return true;
        }
        if (schemaInvalid) {
            return false;
        }
        synchronized (schemaLock) {
            if (schemaReady) {
                return true;
            }
            if (schemaInvalid) {
                return false;
            }
            try {
                val startedAt = System.currentTimeMillis();
                val result = flyway.migrate();
                log.info("Metrics schema migrated: {} migration(s) applied, now at version {} ({}ms)",
                    result.migrationsExecuted, result.targetSchemaVersion, System.currentTimeMillis() - startedAt);
                schemaReady = true;
            } catch (FlywayException ex) {
                if (isValidationFailure(ex)) {
                    // Not transient: an applied migration was edited, removed or reordered. Retrying would
                    // fail identically forever behind a WARN, so stop and say so loudly, once.
                    schemaInvalid = true;
                    log.error("Metrics database schema failed Flyway validation; metrics are DISABLED until the "
                        + "migrations in {} are fixed and the application restarted. Never edit an applied "
                        + "migration: add a new V<n> file instead.", MIGRATIONS, ex);
                } else {
                    log.warn("Metrics database schema could not be migrated, will retry on next use: {}", ex.getMessage());
                }
            }
            return schemaReady;
        }
    }

    private static boolean isValidationFailure(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof FlywayValidateException) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void recordView(@NonNull String uuid, @NonNull String addr) {
        synchronized (viewed) {
            recordMetric(viewed, uuid, addr);
        }
    }

    @Override
    public void recordDownload(@NonNull String uuid, @NonNull String addr) {
        synchronized (downloaded) {
            recordMetric(downloaded, uuid, addr);
        }
    }

    /**
     * Cached because this is called while a record page renders, so an uncached read puts a database
     * query directly on the render critical path.
     */
    @Override
    @Cacheable(cacheNames = VIEW_TOTALS_CACHE, unless = "#result == null")
    public @Nullable Integer totalViews(@NonNull String uuid) {
        return totalAmount(VIEW, uuid);
    }

    @Override
    @Cacheable(cacheNames = DOWNLOAD_TOTALS_CACHE, unless = "#result == null")
    public @Nullable Integer totalDownloads(@NonNull String uuid) {
        return totalAmount(DOWNLOAD, uuid);
    }

    @Override
    public boolean hasMetricsFor(@NonNull String uuid) {
        ensureSchema();
        return uuid(uuid)
            .map(id -> Boolean.TRUE.equals(jdbcTemplate.queryForObject(HAS_METRICS_STATEMENT, Boolean.class, id)))
            .orElse(false);
    }

    /**
     * Deletes every view and download of {@code uuid}, and its {@code documents} row, which nothing
     * references once its counts are gone.
     */
    @Override
    public boolean deleteMetricsFor(@NonNull String uuid) {
        ensureSchema();
        val id = uuid(uuid);
        if (id.isEmpty()) {
            return false;
        }
        int deleted = jdbcTemplate.update(DELETE_COUNTS, id.get());
        jdbcTemplate.update(DELETE_DOCUMENT, id.get());
        return deleted > 0;
    }

    @Scheduled(
        initialDelayString = "${metrics.sync.interval-millis}",
        fixedDelayString = "${metrics.sync.interval-millis}"
    )
    public void syncDB() {
        syncLock.lock();
        try {
            if (writePendingCounts(Deadline.NONE)) {
                lastSuccessfulSync = clock.instant().getEpochSecond();
            }
        } finally {
            syncLock.unlock();
        }
    }

    /**
     * Flush the accumulated metrics count(s) from memory to database during application shutdown
     */
    @PreDestroy
    public void flushOnShutdown() {
        val pendingViews = viewed.size();
        val pendingDownloads = downloaded.size();
        if (pendingViews == 0 && pendingDownloads == 0) {
            log.info("Shutdown: no metric counts pending since the last sync, nothing to flush");
            return;
        }
        val budgetMillis = shutdownFlushTimeoutMillis;
        val deadline = Deadline.after(budgetMillis);
        val startedAt = System.nanoTime();
        log.info("Shutdown: flushing metric counts for {} viewed and {} downloaded document(s) (budget {}ms)",
            pendingViews, pendingDownloads, budgetMillis);

        boolean locked;
        try {
            locked = syncLock.tryLock(deadline.remainingNanos(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            locked = false;
        }
        if (!locked) {
            log.warn("Shutdown: the scheduled metrics sync was still running after {}ms; counts for {} viewed "
                    + "and {} downloaded document(s) were not flushed and are lost",
                budgetMillis, viewed.size(), downloaded.size());
            return;
        }
        try {
            val complete = writePendingCounts(deadline);
            val tookMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
            if (complete) {
                log.info("Shutdown: metric counts flushed in {}ms", tookMillis);
            } else {
                log.warn("Shutdown: metric counts flush incomplete after {}ms, see the warnings above for "
                    + "what was not written", tookMillis);
            }
        } catch (RuntimeException e) {
            log.error("Shutdown: metric counts flush failed", e);
        } finally {
            syncLock.unlock();
        }
    }

    private boolean writePendingCounts(Deadline deadline) {
        log.info("Exporting metric counts");
        if (!ensureSchema()) {
            log.warn("Metrics database unavailable, keeping counts in memory until the next sync");
            return false;
        }
        val windowStart = lastRun;
        val windowEnd = clock.instant().getEpochSecond();
        lastRun = windowEnd;
        val views = syncTable(VIEW, viewed, windowStart, windowEnd, deadline);
        val downloads = syncTable(DOWNLOAD, downloaded, windowStart, windowEnd, deadline);
        if (!views.complete() || !downloads.complete()) {
            return false;
        }
        if (views.written() + downloads.written() == 0) {
            // Nothing written (a quiet hour, or only unknown records): no database I/O has happened, and
            // ensureSchema() does not touch the database once the schema is ready, so prove reachability
            // before reporting success. Otherwise a quiet hour would advance lastSuccessfulSync during an outage.
            return pingDatabase();
        }
        return true;
    }

    private boolean pingDatabase() {
        try {
            jdbcTemplate.queryForObject(PING, Integer.class);
            return true;
        } catch (DataAccessException e) {
            log.warn("Metrics database unreachable during a sync with nothing to write: {}", e.getMessage());
            return false;
        }
    }

    /** Outcome of syncing one metric type: whether every count was written, and how many rows were. */
    private record SyncResult(boolean complete, int written) {
        static final SyncResult NOTHING = new SyncResult(true, 0);
    }

    private SyncResult syncTable(String metricType, Map<String, Set<String>> tableMap,
                                 long windowStart, long windowEnd, Deadline deadline) {
        Map<String, Integer> drained = new HashMap<>();
        synchronized (tableMap) {
            tableMap.forEach((doc, addrs) -> drained.put(doc, addrs.size()));
            tableMap.clear();
        }
        if (drained.isEmpty()) {
            return SyncResult.NOTHING;
        }
        return syncDBHelper(metricType, drained, windowStart, windowEnd, deadline);
    }

    /**
     * Nightly refresh of titles and record types. A record the catalogue no longer has is marked
     * {@code removed_at = now()}: its counts are kept, but it drops out of {@link #DOCUMENTS_QUERY}, so it
     * is not re-read (and does not log an ERROR) every night forever. A later count for the same id, i.e.
     * the record has come back, clears the mark through the upsert in {@link #insertCount}.
     */
    @Scheduled(cron = "0 0 1 * * *")
    public void updateDB() {
        log.info("Updating document titles and record types");
        if (!ensureSchema()) {
            return;
        }
        jdbcTemplate.queryForList(DOCUMENTS_QUERY, String.class).forEach(doc -> {
            val id = UUID.fromString(doc);
            try {
                log.debug("UPDATING title and type of document ID {}", doc);
                MetadataDocument document = documentRepository.read(doc);
                if (document == null) {
                    markRemoved(id, doc);
                    return;
                }
                jdbcTemplate.update(UPDATE_STATEMENT, document.getTitle(), document.getType(), id, document.getTitle(), document.getType());
            } catch (Exception e) {
                if (DocumentRepositoryException.isNotFound(e)) {
                    markRemoved(id, doc);
                } else {
                    log.error("Error reading document from repository {}", doc, e);
                }
            }
        });
    }

    private void markRemoved(UUID id, String doc) {
        try {
            if (jdbcTemplate.update(MARK_REMOVED, id) > 0) {
                log.info("Document {} is no longer in the catalogue; marked removed, its counts are kept", doc);
            }
        } catch (DataAccessException e) {
            log.error("Error marking document {} as removed", doc, e);
        }
    }

    private void recordMetric(@NonNull Map<String, Set<String>> map, @NonNull String uuid, @NonNull String addr) {
        map.computeIfAbsent(uuid, k -> new HashSet<>()).add(addr);
    }

    private @Nullable Integer totalAmount(@NonNull String metricType, @NonNull String uuid) {
        val id = uuid(uuid);
        if (id.isEmpty()) {
            return 0;
        }
        try {
            return jdbcTemplate.queryForObject(TOTAL_STATEMENT, Integer.class, id.get(), metricType);
        } catch (DataAccessException ex) {
            log.warn("Could not read {} total for {}: {}", metricType, uuid, ex.getMessage());
            return null;
        }
    }

    private SyncResult syncDBHelper(String metricType, Map<String, Integer> drained,
                                    long windowStart, long windowEnd, Deadline deadline) {
        int written = 0;
        int skippedDocuments = 0;
        int skippedAmount = 0;
        boolean writeFailed = false;
        for (val entry : drained.entrySet()) {
            val doc = entry.getKey();
            val amount = entry.getValue();
            if (deadline.hasPassed()) {
                skippedDocuments++;
                skippedAmount += amount;
                continue;
            }
            val id = uuid(doc);
            if (id.isEmpty()) {
                log.warn("Not writing {} {}(s) for {}: not a UUID", amount, metricType, doc);
                continue;
            }
            String title = null;
            String recordType = null;
            try {
                MetadataDocument document = documentRepository.read(doc);
                if (document == null) {
                    log.warn("Not writing {} {}(s) for {}: no such record", amount, metricType, doc);
                    continue;
                }
                title = document.getTitle();
                recordType = document.getType();
            } catch (Exception e) {
                if (DocumentRepositoryException.isNotFound(e)) {
                    log.warn("Not writing {} {}(s) for {}: no such record", amount, metricType, doc);
                    continue;
                }
                log.error("Error reading document from repository {}; keeping the count without a title", doc, e);
            }
            try {
                insertCount(id.get(), metricType, amount, windowStart, windowEnd, title, recordType);
                countRecord(metricType, WRITTEN);
                written++;
            } catch (DataAccessException e) {
                countRecord(metricType, FAILED);
                writeFailed = true;
                log.error("Error writing {} {}(s) for {}", amount, metricType, doc, e);
            }
        }
        if (skippedDocuments > 0) {
            log.warn("Metrics flush ran out of time: {} {}(s) across {} of {} document(s) were not written",
                skippedAmount, metricType, skippedDocuments, drained.size());
            return new SyncResult(false, written);
        }
        return new SyncResult(!writeFailed, written);
    }

    private void insertCount(UUID id, String metricType, int amount, long windowStart, long windowEnd,
                             @Nullable String title, @Nullable String recordType) {
        jdbcTemplate.execute((java.sql.Connection connection) -> {
            val autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (val upsert = connection.prepareStatement(UPSERT_DOCUMENT);
                 val insert = connection.prepareStatement(INSERT_COUNT)) {
                upsert.setObject(1, id);
                upsert.setString(2, title);
                upsert.setString(3, recordType);
                upsert.executeUpdate();
                val day = countedDay(windowEnd);
                insert.setObject(1, id);
                insert.setString(2, metricType);
                insert.setObject(3, countedOn(day));
                insert.setInt(4, amount);
                insert.executeUpdate();
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(autoCommit);
            }
            return null;
        });
    }

    /**
     * The UTC day a sync window is counted in: the day of its end, so a window
     * crossing midnight goes to the later day. The window end is exclusive, so a window ending exactly at
     * 00:00:00 belongs to the day before.
     */
    static LocalDate countedDay(long windowEndEpochSecond) {
        return Instant.ofEpochSecond(windowEndEpochSecond).minusNanos(1_000).atOffset(ZoneOffset.UTC).toLocalDate();
    }

    /** {@code counted_on} of a daily row: 00:00:00 UTC of that day. */
    static OffsetDateTime countedOn(LocalDate day) {
        return day.atStartOfDay().atOffset(ZoneOffset.UTC);
    }

    private static Optional<UUID> uuid(String document) {
        return UUID_PATTERN.matcher(document).matches() ? Optional.of(UUID.fromString(document)) : Optional.empty();
    }

    /**
     * Check if the preset time {@code atNanos} has passed
     */
    private record Deadline(long atNanos, boolean bounded) {
        static final Deadline NONE = new Deadline(0, false);

        static Deadline after(long millis) {
            return new Deadline(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis), true);
        }

        boolean hasPassed() {
            return bounded && System.nanoTime() - atNanos >= 0;
        }

        long remainingNanos() {
            return bounded ? Math.max(0, atNanos - System.nanoTime()) : Long.MAX_VALUE;
        }
    }

    public List<Map<String,String>> getMetricsReport(Instant startDate, Instant endDate, String orderBy, String ordering, List<String> recordType, String docId, Integer noOfRecords) {
        ensureSchema();

        List<Object> params = new ArrayList<>();
        StringBuilder where = new StringBuilder("TRUE");
        // Each row is a whole UTC day, identified by counted_on (00:00:00 UTC). startDate is inclusive and
        // endDate exclusive: MetricsReportController passes the start of the day after the last one.
        if (startDate != null) {
            where.append(" AND m.counted_on >= ?");
            params.add(startDate.atOffset(ZoneOffset.UTC));
        }
        if (endDate != null) {
            where.append(" AND m.counted_on < ?");
            params.add(endDate.atOffset(ZoneOffset.UTC));
        }
        if (recordType != null && !recordType.isEmpty()) {
            where.append(" AND d.record_type IN (").append(String.join(",", Collections.nCopies(recordType.size(), "?"))).append(")");
            params.addAll(recordType);
        }
        if (docId != null && !docId.isBlank()) {
            // Exact match on the primary key, so the lookup is indexed. An ID that is not a UUID can
            // match no document, so the database is not queried at all
            UUID documentId;
            try {
                documentId = UUID.fromString(docId.strip());
            } catch (IllegalArgumentException e) {
                return List.of();
            }
            where.append(" AND d.document_id = ?");
            params.add(documentId);
        }

        String order = "document";
        if (orderBy != null && !orderBy.isBlank()) {
            String column = switch (orderBy) {
                case "views", "downloads" -> orderBy;
                default -> "document";
            };
            order = column + ("descending".equals(ordering) ? " DESC" : "") + ", document";
        }
        params.add(MetricsService.reportLimit(noOfRecords));

        String sql = """
            SELECT d.document_id::text AS document,
                   coalesce(d.doc_title, '') AS doc_title,
                   coalesce(d.record_type, '') AS record_type,
                   coalesce(sum(m.amount) FILTER (WHERE m.metric_type = 'view'), 0) AS views,
                   coalesce(sum(m.amount) FILTER (WHERE m.metric_type = 'download'), 0) AS downloads
            FROM metrics.metric_counts m
            JOIN metrics.documents d ON d.document_id = m.document_id
            WHERE %s
            GROUP BY d.document_id, d.doc_title, d.record_type
            ORDER BY %s
            LIMIT ?
            """.formatted(where, order);
        log.debug("Metrics report sql: {}", sql);

        return jdbcTemplate.execute((ConnectionCallback<List<Map<String, String>>>) connection ->
            runReport(connection, sql, params.toArray()));
    }

    /**
     * Runs the report with its own, longer limits ({@link #REPORT_QUERY_TIMEOUT},
     * {@link #REPORT_NETWORK_TIMEOUT}) rather than the pool's socketTimeout, then puts the connection's
     * network timeout back so the pooled connection keeps the pool's short one.
     *
     * <p>If the network timeout fires, pgjdbc closes the connection and putting the timeout back throws
     * too. That failure is logged and dropped, so the report's own exception (the real cause) is the one
     * thrown; Hikari resets the timeout when the connection returns to the pool anyway.</p>
     */
    static List<Map<String, String>> runReport(java.sql.Connection connection, String sql, Object[] args)
        throws SQLException {
        int networkTimeout = connection.getNetworkTimeout();
        connection.setNetworkTimeout(Runnable::run, (int) REPORT_NETWORK_TIMEOUT.toMillis());
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            // PostgreSQL cancels the query itself, so it does not run on after the report gives up
            statement.setQueryTimeout((int) REPORT_QUERY_TIMEOUT.toSeconds());
            // Bound the same way as JdbcTemplate.query(sql, rowMapper, args)
            new ArgumentPreparedStatementSetter(args).setValues(statement);
            try (ResultSet rs = statement.executeQuery()) {
                return new RowMapperResultSetExtractor<>(new ReportMapper()).extractData(rs);
            }
        } finally {
            try {
                connection.setNetworkTimeout(Runnable::run, networkTimeout);
            } catch (SQLException e) {
                log.warn("Could not put the connection's network timeout back after the metrics report", e);
            }
        }
    }

    static class ReportMapper implements RowMapper<Map<String, String>> {
        @Override
        public Map<String, String> mapRow(ResultSet rs, int map) throws SQLException {
            LinkedHashMap<String, String> row = new LinkedHashMap<>();
            row.put("document", rs.getString("document"));
            row.put("docTitle", rs.getString("doc_title"));
            row.put("recordType", rs.getString("record_type"));
            row.put("views", String.valueOf(rs.getInt("views")));
            row.put("downloads", String.valueOf(rs.getInt("downloads")));
            return row;
        }
    }
}

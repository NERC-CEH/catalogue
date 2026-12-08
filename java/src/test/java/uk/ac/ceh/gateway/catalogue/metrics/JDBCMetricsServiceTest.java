package uk.ac.ceh.gateway.catalogue.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import lombok.SneakyThrows;
import lombok.val;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import uk.ac.ceh.components.datastore.git.GitFileNotFoundException;
import uk.ac.ceh.gateway.catalogue.gemini.GeminiDocument;
import uk.ac.ceh.gateway.catalogue.model.MetadataDocument;
import uk.ac.ceh.gateway.catalogue.repository.DocumentRepository;
import uk.ac.ceh.gateway.catalogue.repository.DocumentRepositoryException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

/**
 * {@link JDBCMetricsService} against a real PostgreSQL whose schema is created by the Flyway
 */
@ExtendWith(MockitoExtension.class)
class JDBCMetricsServiceTest {
    private static final String IMAGE = "postgres:18.7-alpine";

    private static final String TEST_DOCUMENT = "123e4567-e89b-12d3-a456-426614174000";
    private static final String OTHER_DOCUMENT = "123e4567-e89b-12d3-a456-426614174999";
    private static final String DOC1 = "abcd0001-0000-4000-8000-000000000001";
    private static final String DOC2 = "abcd0002-0000-4000-8000-000000000002";
    private static final String DOC3 = "abcd0003-0000-4000-8000-000000000003";
    private static final String DOC4 = "abcd0004-0000-4000-8000-000000000004";
    private static final String TEST_IP1 = "192.0.2.1";
    private static final String TEST_IP2 = "192.0.2.2";

    private static PostgreSQLContainer postgres;
    private static DataSource postgresDataSource;

    @Mock private DocumentRepository documentRepository;
    private final MetadataDocument doc = new GeminiDocument();
    private SeverableDataSource dataSource;
    private JDBCMetricsService service;
    private JdbcTemplate jdbc;

    @BeforeAll
    static void startPostgres() {
        val externalUrl = System.getenv("METRICS_TEST_POSTGRES_URL");
        if (externalUrl != null) {
            postgresDataSource = new DriverManagerDataSource(externalUrl,
                envOr("METRICS_TEST_POSTGRES_USER", "catalogue"),
                envOr("METRICS_TEST_POSTGRES_PASSWORD", "catalogue"));
            awaitConnection(postgresDataSource, externalUrl);
        } else {
            assertThat("METRICS_TEST_POSTGRES_URL must be set in CI; see the class javadoc",
                System.getenv("CI"), is(nullValue()));
            assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker is not available");
            postgres = new PostgreSQLContainer(IMAGE)
                .withDatabaseName("catalogue")
                .withUsername("catalogue")
                .withPassword("catalogue");
            postgres.start();
            postgresDataSource = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        }
        // Only the metrics schema: anything else in a shared CI database is left alone.
        new JdbcTemplate(postgresDataSource).execute("DROP SCHEMA IF EXISTS metrics CASCADE");
    }

    @AfterAll
    static void stopPostgres() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    @BeforeEach
    void setup() {
        dataSource = new SeverableDataSource(postgresDataSource);
        service = new JDBCMetricsService(dataSource, documentRepository, new SimpleMeterRegistry());
        assertThat(service.ensureSchema(), is(true));
        jdbc = new JdbcTemplate(postgresDataSource);
        jdbc.execute("TRUNCATE metrics.metric_counts, metrics.documents");
        doc.setTitle("default Test Title");
        doc.setType("default dataset");
    }

    // ---------------------------------------------------------------- schema

    @Test
    void flywayCreatedTheSchemaFromV1AndV2() {
        assertThat(jdbc.queryForList(
                "SELECT version FROM metrics.flyway_schema_history WHERE success AND type = 'SQL' ORDER BY installed_rank",
                String.class),
            contains(equalTo("1"), equalTo("2")));
    }

    /** The database is shared: everything Flyway creates is in "metrics", nothing in "public". */
    @Test
    void everythingIsCreatedInTheMetricsSchemaAndNothingInPublic() {
        assertThat(jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'metrics' ORDER BY table_name",
                String.class),
            contains("documents", "flyway_schema_history", "metric_counts"));
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public'", Integer.class),
            is(0));
    }

    /** The one catalogue login sees every schema, so a same-named table elsewhere must be ignored. */
    @Test
    void aSameNamedTableInAnotherSchemaIsIgnored() {
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS other");
        jdbc.execute("CREATE TABLE IF NOT EXISTS other.metric_counts (document_id uuid, metric_type text, amount integer)");
        jdbc.update("INSERT INTO other.metric_counts VALUES (?, 'view', 99)", UUID.fromString(DOC1));
        try {
            insert("view", 1721952000L, DOC1, 1, "t", "a");

            assertThat(service.totalViews(DOC1), is(1));
        } finally {
            jdbc.execute("DROP SCHEMA other CASCADE");
        }
    }

    @Test
    void bothTablesHaveAPrimaryKey() {
        assertThat(primaryKeyColumns("documents"), contains(equalTo("document_id")));
        assertThat(primaryKeyColumns("metric_counts"), contains(equalTo("id")));
    }

    /** Safe for every pod to migrate on startup: an up-to-date schema is a no-op. */
    @Test
    void migratingAnUpToDateDatabaseIsANoOp() {
        assertThat(JDBCMetricsService.flyway(postgresDataSource).load().migrate().migrationsExecuted, is(0));
    }

    // ---------------------------------------------------------------- query plans

    @Test
    void totalsSumIsAnIndexOnlyScan() {
        seedBackgroundRows();
        insert("view", 1721952000L, DOC1, 1, "t", "a");
        jdbc.execute("VACUUM ANALYZE metrics.metric_counts");

        val plan = explain(JDBCMetricsService.TOTAL_STATEMENT, UUID.fromString(DOC1), "view");

        assertThat(plan, containsString("Index Only Scan using ux_metric_counts_document_type_day"));
    }

    /**
     * V2 is schema only: on a database that still has hourly rows (the manual roll-up was not run) it must
     * refuse, and leave the database at V1, rather than add the unique index to hourly data.
     */
    @Test
    void v2RefusesADatabaseThatStillHasHourlyRows() {
        val schema = "v2_guard_test";
        jdbc.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        try {
            JDBCMetricsService.flyway(postgresDataSource).schemas(schema).defaultSchema(schema)
                .target("1").load().migrate();
            jdbc.update("INSERT INTO " + schema + ".documents (document_id) VALUES (?)", UUID.fromString(DOC1));
            jdbc.update("INSERT INTO " + schema + ".metric_counts (document_id, metric_type, counted_from, counted_until, amount) "
                + "VALUES (?, 'view', ?, ?, 1)", UUID.fromString(DOC1), at(1721952000L), at(1721955600L));

            val ex = org.junit.jupiter.api.Assertions.assertThrows(org.flywaydb.core.api.FlywayException.class,
                () -> JDBCMetricsService.flyway(postgresDataSource).schemas(schema).defaultSchema(schema)
                    .load().migrate());

            assertThat(ex.getMessage(), containsString("01_daily_metric_counts.sql"));
            assertThat(jdbc.queryForList("SELECT version FROM " + schema + ".flyway_schema_history "
                + "WHERE success AND version IS NOT NULL ORDER BY installed_rank", String.class),
                contains(equalTo("1")));
        } finally {
            jdbc.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    /**
     * V2 replaces idx_metric_counts_document_type with the unique daily index, and idx_metric_counts_counted_from
     * with idx_metric_counts_counted_on: two secondary indexes, not three.
     */
    @Test
    void metricCountsHasOnlyThePrimaryKeyAndTwoIndexes() {
        val indexes = jdbc.queryForList(
            "SELECT indexname FROM pg_indexes WHERE schemaname = 'metrics' AND tablename = 'metric_counts' ORDER BY 1",
            String.class);
        assertThat(indexes, contains(
            equalTo("idx_metric_counts_counted_on"),
            equalTo("metric_counts_pkey"),
            equalTo("ux_metric_counts_document_type_day")));
    }

    /** V2 renames counted_from to counted_on and drops counted_until, which was always counted_on + 1 day - 1 ms. */
    @Test
    void metricCountsIsKeyedByCountedOnWithoutCountedUntil() {
        assertThat(jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = 'metrics' AND table_name = 'metric_counts' ORDER BY ordinal_position
                """, String.class),
            contains("id", "document_id", "metric_type", "counted_on", "amount"));
    }

    @Test
    void reportDateRangeUsesTheCountedOnIndex() {
        seedBackgroundRows();
        insert("view", 1721952000L, DOC1, 1, "t", "a");
        jdbc.execute("VACUUM ANALYZE metrics.metric_counts");

        val plan = explain("""
            SELECT m.document_id FROM metrics.metric_counts m
            WHERE m.counted_on >= ? AND m.counted_on < ?
            """, at(1721952000L), at(1722124800L));

        assertThat(plan, containsString("idx_metric_counts_counted_on"));
    }

    // ---------------------------------------------------------------- recording and totals

    @SneakyThrows
    @Test
    void testRecordView() {
        //given
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        //when
        service.recordView(TEST_DOCUMENT, TEST_IP1);
        service.recordView(TEST_DOCUMENT, TEST_IP1);
        service.recordView(TEST_DOCUMENT, TEST_IP2);
        service.syncDB();

        //then
        assertThat(getDocumentsAndAmounts("view"), contains(contains(TEST_DOCUMENT, 2)));
    }

    @SneakyThrows
    @Test
    void testRecordDownload() {
        //given
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        //when
        service.recordDownload(TEST_DOCUMENT, TEST_IP1);
        service.recordDownload(TEST_DOCUMENT, TEST_IP1);
        service.recordDownload(TEST_DOCUMENT, TEST_IP2);
        service.syncDB();

        //then
        assertThat(getDocumentsAndAmounts("download"), contains(contains(TEST_DOCUMENT, 2)));
    }

    @SneakyThrows
    @Test
    void testCountViews() {
        val howMany = 3;
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        //given
        IntStream.range(0, howMany).forEach(_i -> {
            service.recordView(TEST_DOCUMENT, TEST_IP1);
            service.recordView(TEST_DOCUMENT, TEST_IP2);
            service.syncDB();
        });

        //when
        val amount = service.totalViews(TEST_DOCUMENT);

        //then
        assertThat(amount, equalTo(2 * howMany));
    }

    @SneakyThrows
    @Test
    void testCountDownloads() {
        val howMany = 3;
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        //given
        IntStream.range(0, howMany).forEach(_i -> {
            service.recordDownload(TEST_DOCUMENT, TEST_IP1);
            service.recordDownload(TEST_DOCUMENT, TEST_IP2);
            service.syncDB();
        });

        //when
        val amount = service.totalDownloads(TEST_DOCUMENT);

        //then
        assertThat(amount, equalTo(2 * howMany));
    }

    /**
     * A transient repository fault (the record exists but could not be read) keeps the count;
     * {@code doc_title} NULL means "never resolved" and the nightly refresh fills it in.
     */
    @SneakyThrows
    @Test
    void aCountIsKeptWhenTheRecordExistsButCannotBeReadAndItsTitleIsResolvedLater() {
        given(documentRepository.read(TEST_DOCUMENT))
            .willThrow(new RuntimeException("repository down"))
            .willReturn(document("resolved", "dataset"));
        service.recordView(TEST_DOCUMENT, TEST_IP1);

        service.syncDB();
        assertThat(service.totalViews(TEST_DOCUMENT), equalTo(1));
        assertThat(jdbc.queryForObject("SELECT doc_title IS NULL FROM metrics.documents", Boolean.class), is(true));

        service.updateDB();
        assertThat(jdbc.queryForList("SELECT doc_title FROM metrics.documents", String.class), containsInAnyOrder("resolved"));
    }

    /** #246: an unknown UUID (e.g. a random /download/{uuid}) must not create a documents row or a count. */
    @SneakyThrows
    @Test
    void aCountForARecordThatDoesNotExistIsDropped() {
        given(documentRepository.read(TEST_DOCUMENT)).willThrow(notFound(TEST_DOCUMENT));
        service.recordDownload(TEST_DOCUMENT, TEST_IP1);
        service.recordView(TEST_DOCUMENT, TEST_IP1);

        service.syncDB();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM metrics.metric_counts", Integer.class), is(0));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM metrics.documents", Integer.class), is(0));
    }

    /** The upsert's coalesce: a failed repository read never replaces a known title with NULL. */
    @SneakyThrows
    @Test
    void anUnresolvedTitleNeverOverwritesAKnownOne() {
        given(documentRepository.read(TEST_DOCUMENT))
            .willReturn(document("known", "dataset"))
            .willThrow(new RuntimeException("repository down"));
        service.recordView(TEST_DOCUMENT, TEST_IP1);
        service.syncDB();
        service.recordView(TEST_DOCUMENT, TEST_IP2);
        service.syncDB();

        assertThat(jdbc.queryForList("SELECT doc_title FROM metrics.documents", String.class), containsInAnyOrder("known"));
        assertThat(service.totalViews(TEST_DOCUMENT), equalTo(2));
    }

    /** {@code document_id} is uuid. The UUID check comes before the repository read, so it is never called. */
    @Test
    void nonUuidDocumentIdsReadAsEmptyAndAreNotWritten() {
        service.recordView("not-a-uuid", TEST_IP1);

        service.syncDB();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM metrics.metric_counts", Integer.class), is(0));
        assertThat(service.totalViews("not-a-uuid"), equalTo(0));
        assertThat(service.hasMetricsFor("not-a-uuid"), is(false));
        assertThat(service.deleteMetricsFor("not-a-uuid"), is(false));
        verifyNoInteractions(documentRepository);
    }

    // ---------------------------------------------------------------- outages

    /**
     * A view counter is read while rendering a record page, so a database failure must come back as an
     * absent count, leaving the page to render without it, rather than 500ing the page.
     */
    @Test
    void totalsAreAbsentRatherThanThrowingWhenTheDatabaseIsUnavailable() {
        //given the database cannot be reached
        dataSource.sever();

        //when/then no exception escapes, and the counts report themselves as unavailable
        assertThat(service.totalViews(TEST_DOCUMENT), is(nullValue()));
        assertThat(service.totalDownloads(TEST_DOCUMENT), is(nullValue()));
    }

    /**
     * The startup-failure policy: the catalogue must start when the metrics database is down.
     */
    @Test
    void serviceStartsWhenTheDatabaseIsUnreachable() {
        //given a database that is down before the service is created
        val severed = new SeverableDataSource(postgresDataSource);
        severed.sever();

        //when the service is constructed and the startup hook runs
        val startingService = new JDBCMetricsService(severed, documentRepository, new SimpleMeterRegistry());
        val attemptsDuringConstruction = severed.connectionAttempts();
        startingService.initialiseSchemaOnStartup();

        //then neither threw, the constructor did no I/O, and the schema is reported as not ready
        assertThat(attemptsDuringConstruction, is(0));
        assertThat(startingService.ensureSchema(), is(false));
        assertThat(startingService.totalViews(TEST_DOCUMENT), is(nullValue()));
    }

    /**
     * A database that was down at startup must be migrated once it is back, without a restart. The
     * hourly sync is the path guaranteed to run, so recovery is asserted through it.
     */
    @SneakyThrows
    @Test
    void schemaIsMigratedOnFirstUseAfterTheDatabaseComesBack() {
        //given the service started while the database was down
        val severed = new SeverableDataSource(postgresDataSource);
        severed.sever();
        val recoveringService = new JDBCMetricsService(severed, documentRepository, new SimpleMeterRegistry());
        recoveringService.initialiseSchemaOnStartup();
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        recoveringService.recordView(TEST_DOCUMENT, TEST_IP1);

        //when the database comes back and the hourly sync runs
        severed.restore();
        recoveringService.syncDB();

        //then the schema is ready and the count was written
        assertThat(recoveringService.ensureSchema(), is(true));
        assertThat(recoveringService.totalViews(TEST_DOCUMENT), equalTo(1));
    }

    @SneakyThrows
    @Test
    void syncKeepsCountsInMemoryUntilTheSchemaCanBeMigrated() {
        //given a service that started while the database was down, and has recorded a view and a download
        val severed = new SeverableDataSource(postgresDataSource);
        severed.sever();
        val startingService = new JDBCMetricsService(severed, documentRepository, new SimpleMeterRegistry());
        startingService.initialiseSchemaOnStartup();
        startingService.recordView(TEST_DOCUMENT, TEST_IP1);
        startingService.recordDownload(TEST_DOCUMENT, TEST_IP1);

        //when the hourly sync runs with the database still down
        startingService.syncDB();

        //then it gave up at the migration attempt, without reading any documents
        verifyNoInteractions(documentRepository);

        //when the database comes back and the next sync runs
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        severed.restore();
        startingService.syncDB();

        //then the counts recorded during the outage were written
        assertThat(startingService.totalViews(TEST_DOCUMENT), equalTo(1));
        assertThat(startingService.totalDownloads(TEST_DOCUMENT), equalTo(1));
    }

    // ---------------------------------------------------------------- sync windows

    /**
     * Regression test for the epoch-0 window: the first sync after every start used to write a window
     * opening on 1 January 1970. The first window must open when the service was created.
     */
    @SneakyThrows
    @Test
    void firstSyncAfterConstructionWritesATruthfulWindowNotTheEpoch() {
        //given a service created at a known instant, and a view recorded during its first hour
        val bootedAt = Instant.parse("2026-10-19T09:00:00Z");
        val clock = new MutableClock(bootedAt);
        val freshService = new JDBCMetricsService(dataSource, documentRepository, clock, new SimpleMeterRegistry());
        assertThat(freshService.ensureSchema(), is(true));
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        freshService.recordView(TEST_DOCUMENT, TEST_IP1);

        //when the first hourly sync runs
        clock.advance(Duration.ofHours(1));
        freshService.syncDB();

        //then the count is in the daily row of the day the window ended, not 1970
        assertThat(getWindows("view"), contains(day("2026-10-19")));
    }

    /** Each sync's window starts where the previous one ended: no gaps, no overlaps. */
    @SneakyThrows
    @Test
    void consecutiveSyncWindowsAreContiguous() {
        //given
        val bootedAt = Instant.parse("2026-10-19T09:00:00Z");
        val clock = new MutableClock(bootedAt);
        val freshService = new JDBCMetricsService(dataSource, documentRepository, clock, new SimpleMeterRegistry());
        assertThat(freshService.ensureSchema(), is(true));
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);

        //when two hourly syncs run, each with a view recorded before it
        freshService.recordView(TEST_DOCUMENT, TEST_IP1);
        clock.advance(Duration.ofHours(1));
        freshService.syncDB();
        freshService.recordView(TEST_DOCUMENT, TEST_IP2);
        clock.advance(Duration.ofHours(1));
        freshService.syncDB();

        //then both hours are added to one daily row
        assertThat(getWindows("view"), contains(day("2026-10-19")));
        assertThat(getDocumentsAndAmounts("view"), contains(contains(TEST_DOCUMENT, 2)));
    }

    /** A window crossing midnight is counted in the day of its end. */
    @SneakyThrows
    @Test
    void aWindowCrossingMidnightIsCountedInTheDayItEnds() {
        val clock = new MutableClock(Instant.parse("2026-12-01T23:30:00Z"));
        val freshService = new JDBCMetricsService(dataSource, documentRepository, clock, new SimpleMeterRegistry());
        assertThat(freshService.ensureSchema(), is(true));
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);

        freshService.recordView(TEST_DOCUMENT, TEST_IP1);
        clock.advance(Duration.ofHours(1));
        freshService.syncDB();

        assertThat(getWindows("view"), contains(day("2026-12-02")));
    }

    /** A window's end is exclusive, so a window ending exactly at 00:00:00 belongs to the day before. */
    @SneakyThrows
    @Test
    void aWindowEndingExactlyAtMidnightIsCountedInTheDayBefore() {
        val clock = new MutableClock(Instant.parse("2026-12-01T23:00:00Z"));
        val freshService = new JDBCMetricsService(dataSource, documentRepository, clock, new SimpleMeterRegistry());
        assertThat(freshService.ensureSchema(), is(true));
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);

        freshService.recordView(TEST_DOCUMENT, TEST_IP1);
        clock.advance(Duration.ofHours(1));
        freshService.syncDB();

        assertThat(getWindows("view"), contains(day("2026-12-01")));
    }

    @Test
    void theDailyRowIsCountedOnMidnightUtc() {
        assertThat(JDBCMetricsService.countedOn(java.time.LocalDate.parse("2026-12-01")),
            equalTo(OffsetDateTime.parse("2026-12-01T00:00:00Z")));
    }

    /** A window held over an outage must still open at construction, not at 0. */
    @SneakyThrows
    @Test
    void windowHeldOverAnOutageStillStartsAtConstruction() {
        //given a service that started while its database was down
        val severed = new SeverableDataSource(postgresDataSource);
        severed.sever();
        val bootedAt = Instant.parse("2026-10-19T09:00:00Z");
        val clock = new MutableClock(bootedAt);
        val startingService = new JDBCMetricsService(severed, documentRepository, clock, new SimpleMeterRegistry());
        startingService.initialiseSchemaOnStartup();
        startingService.recordView(TEST_DOCUMENT, TEST_IP1);

        //when the first sync is skipped, and the second runs once the database is back
        clock.advance(Duration.ofHours(1));
        startingService.syncDB();
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        severed.restore();
        clock.advance(Duration.ofHours(1));
        startingService.syncDB();

        //then the held-over count lands in that day's row
        assertThat(getWindows("view"), contains(day("2026-10-19")));
    }

    /** Epoch seconds pass 2^31 in January 2038; the timestamptz columns must store later windows intact. */
    @SneakyThrows
    @Test
    void windowsAfter2038AreStoredIntact() {
        //given a service running in 2040
        val bootedAt = Instant.parse("2040-01-01T00:00:00Z");
        val clock = new MutableClock(bootedAt);
        val freshService = new JDBCMetricsService(dataSource, documentRepository, clock, new SimpleMeterRegistry());
        assertThat(freshService.ensureSchema(), is(true));
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        freshService.recordView(TEST_DOCUMENT, TEST_IP1);

        //when
        clock.advance(Duration.ofHours(1));
        freshService.syncDB();

        //then it reads back unchanged, and the report's date filters still find it
        assertThat(getWindows("view"), contains(day("2040-01-01")));
        assertThat(freshService.getMetricsReport(bootedAt, bootedAt.plus(Duration.ofDays(1)),
            null, null, null, null, null), hasSize(1));
    }

    // ---------------------------------------------------------------- nightly title refresh

    @SneakyThrows
    @Test
    void testUpdateView() {
        //given
        given(documentRepository.read(anyString())).willReturn(doc);

        //when
        service.recordView(TEST_DOCUMENT, TEST_IP1);
        service.syncDB();
        assertThat(getTitleAndType(), contains(contains(doc.getTitle(), doc.getType())));

        doc.setTitle("updated Test Title");
        doc.setType("updated dataset");
        service.updateDB();

        //then
        assertThat(getTitleAndType(), contains(contains(doc.getTitle(), doc.getType())));
    }

    @SneakyThrows
    @Test
    void testUpdateDownload() {
        //given
        given(documentRepository.read(anyString())).willReturn(doc);

        //when
        service.recordDownload(TEST_DOCUMENT, TEST_IP1);
        service.syncDB();
        assertThat(getTitleAndType(), contains(contains(doc.getTitle(), doc.getType())));

        doc.setTitle("updated Test Title");
        doc.setType("updated dataset");
        service.updateDB();

        //then
        assertThat(getTitleAndType(), contains(contains(doc.getTitle(), doc.getType())));
    }

    /**
     * A repository failure for one document must not abort the nightly title refresh or escape the
     * scheduler; the row keeps the title it already had until the next run.
     */
    @SneakyThrows
    @Test
    void testUpdateViewThrows() {
        //given the second repository read fails
        given(documentRepository.read(anyString())).willReturn(doc).willThrow(new RuntimeException("Oops"));
        service.recordView(TEST_DOCUMENT, TEST_IP1);
        service.syncDB();

        //when
        service.updateDB();

        //then the failure is swallowed and the existing row is left untouched
        verify(documentRepository, times(2)).read(anyString());
        assertThat(getTitleAndType(), contains(contains("default Test Title", "default dataset")));
    }

    @SneakyThrows
    @Test
    void testUpdateDownloadThrows() {
        //given the second repository read fails
        given(documentRepository.read(anyString())).willReturn(doc).willThrow(new RuntimeException("Oops"));
        service.recordDownload(TEST_DOCUMENT, TEST_IP1);
        service.syncDB();

        //when
        service.updateDB();

        //then the failure is swallowed and the existing row is left untouched
        verify(documentRepository, times(2)).read(anyString());
        assertThat(getTitleAndType(), contains(contains("default Test Title", "default dataset")));
    }

    /** A record deleted from the catalogue is marked removed, keeps its counts, and is not re-read nightly. */
    @SneakyThrows
    @Test
    void updateDBMarksADeletedRecordRemovedAndStopsRereadingIt() {
        //given a record with a count, later deleted from the catalogue
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc).willThrow(notFound(TEST_DOCUMENT));
        service.recordView(TEST_DOCUMENT, TEST_IP1);
        service.syncDB();

        //when the nightly refresh runs twice
        service.updateDB();
        service.updateDB();

        //then it was marked removed on the first run, kept its count and title, and was not read again
        assertThat(jdbc.queryForObject("SELECT removed_at IS NOT NULL FROM metrics.documents", Boolean.class), is(true));
        assertThat(service.totalViews(TEST_DOCUMENT), equalTo(1));
        assertThat(getTitleAndType(), contains(contains("default Test Title", "default dataset")));
        verify(documentRepository, times(2)).read(TEST_DOCUMENT);
    }

    /** A transient failure is not a deletion: removed_at stays NULL and the record is retried next night. */
    @SneakyThrows
    @Test
    void updateDBDoesNotMarkARecordRemovedOnATransientFailure() {
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc).willThrow(new RuntimeException("repository down"));
        service.recordView(TEST_DOCUMENT, TEST_IP1);
        service.syncDB();

        service.updateDB();

        assertThat(jdbc.queryForObject("SELECT removed_at IS NULL FROM metrics.documents", Boolean.class), is(true));
    }

    /** A record that comes back (restored, re-published) is un-removed by its next count. */
    @SneakyThrows
    @Test
    void aCountForARecordThatCameBackClearsRemovedAt() {
        given(documentRepository.read(TEST_DOCUMENT))
            .willReturn(doc).willThrow(notFound(TEST_DOCUMENT)).willReturn(doc);
        service.recordView(TEST_DOCUMENT, TEST_IP1);
        service.syncDB();
        service.updateDB();

        service.recordView(TEST_DOCUMENT, TEST_IP2);
        service.syncDB();

        assertThat(jdbc.queryForObject("SELECT removed_at IS NULL FROM metrics.documents", Boolean.class), is(true));
        assertThat(service.totalViews(TEST_DOCUMENT), equalTo(2));
    }

    // ---------------------------------------------------------------- flyway validation

    /**
     * An edited applied migration is a deployment fault, not an outage: ensureSchema must stop retrying
     * (no further connection attempts) instead of looping forever behind a WARN.
     */
    @Test
    void aFlywayValidationFailureStopsRetrying() {
        jdbc.update("UPDATE metrics.flyway_schema_history SET checksum = checksum + 1 WHERE version = '1'");
        try {
            val counting = new SeverableDataSource(postgresDataSource);
            val validating = new JDBCMetricsService(counting, documentRepository, new SimpleMeterRegistry());

            assertThat(validating.ensureSchema(), is(false));
            val attemptsAfterFirstFailure = counting.connectionAttempts();
            assertThat(validating.ensureSchema(), is(false));
            validating.syncDB();

            assertThat(counting.connectionAttempts(), is(attemptsAfterFirstFailure));
        } finally {
            jdbc.update("UPDATE metrics.flyway_schema_history SET checksum = checksum - 1 WHERE version = '1'");
        }
    }

    /** The pinned V1 checksum is the one Flyway itself recorded (see FlywayMigrationChecksumTest). */
    @Test
    void flywayRecordedThePinnedV1Checksum() {
        assertThat(jdbc.queryForObject(
                "SELECT checksum FROM metrics.flyway_schema_history WHERE version = '1'", Integer.class),
            is(FlywayMigrationChecksumTest.V1_CHECKSUM));
    }

    // ---------------------------------------------------------------- hasMetricsFor / deleteMetricsFor

    @Test
    void hasMetricsForIsFalseWhenNothingIsRecorded() {
        assertThat(service.hasMetricsFor(TEST_DOCUMENT), is(false));
    }

    @SneakyThrows
    @Test
    void hasMetricsForIsTrueWhenOnlyAViewIsRecorded() {
        //given
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        service.recordView(TEST_DOCUMENT, TEST_IP1);
        service.syncDB();

        //when/then
        assertThat(service.hasMetricsFor(TEST_DOCUMENT), is(true));
    }

    @SneakyThrows
    @Test
    void hasMetricsForIsTrueWhenOnlyADownloadIsRecorded() {
        //given
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        service.recordDownload(TEST_DOCUMENT, TEST_IP1);
        service.syncDB();

        //when/then
        assertThat(service.hasMetricsFor(TEST_DOCUMENT), is(true));
    }

    /** Deletion is by document only: another document's counts and documents row must survive. */
    @SneakyThrows
    @Test
    void deleteMetricsForRemovesOnlyTheGivenDocumentsRows() {
        //given
        given(documentRepository.read(anyString())).willReturn(doc);
        service.recordView(TEST_DOCUMENT, TEST_IP1);
        service.recordDownload(TEST_DOCUMENT, TEST_IP1);
        service.recordView(OTHER_DOCUMENT, TEST_IP1);
        service.syncDB();

        //when
        boolean result = service.deleteMetricsFor(TEST_DOCUMENT);

        //then
        assertThat(result, is(true));
        assertThat(getDocumentsAndAmounts("view"), contains(contains(OTHER_DOCUMENT, 1)));
        assertThat(getDocumentsAndAmounts("download"), is(empty()));
        assertThat(service.hasMetricsFor(TEST_DOCUMENT), is(false));
        assertThat(jdbc.queryForList("SELECT document_id::text FROM metrics.documents", String.class),
            contains(equalTo(OTHER_DOCUMENT)));
    }

    @Test
    void deleteMetricsForReturnsFalseWhenThereWasNothingToDelete() {
        assertThat(service.deleteMetricsFor(TEST_DOCUMENT), is(false));
    }

    // ---------------------------------------------------------------- report

    @Test
    void testGetMetricsReport() {
        insert("view", 1721952000L, DOC1, 1, "test1", "a");      // 26 July 2024
        insert("view", 1722038400L, DOC2, 2, "test2", "b");      // 27 July 2024
        insert("view", 1722124800L, DOC3, 3, "test3", "c");      // 28 July 2024
        insert("download", 1721952000L, DOC2, 1, "test2", "b");  // 26 July 2024
        insert("download", 1722038400L, DOC3, 2, "test3", "c");  // 27 July 2024
        insert("download", 1722124800L, DOC4, 3, "test4", "d");  // 28 July 2024

        List<String> recordType = Arrays.asList("a", "c");
        String orderBy = "views";
        String ordering = "descending";
        String docId = DOC1;
        Integer noOfRecords = 1;

        //when/then no record in the supplied dates
        String result = service.getMetricsReport(Instant.parse("2024-07-29T00:00:00Z"), Instant.parse("2024-07-29T23:59:59Z"),
            orderBy, ordering, recordType, docId, noOfRecords).toString();
        assertThat(result, equalTo("[]"));

        Instant startDate = Instant.parse("2024-07-26T00:00:00Z");
        Instant endDate = Instant.parse("2024-07-27T23:59:59Z");
        result = service.getMetricsReport(startDate, null, null, null, null, null, null).toString();
        assertThat(result, equalTo("[" +
            row(DOC1, "test1", "a", 1, 0) + ", " +
            row(DOC2, "test2", "b", 2, 1) + ", " +
            row(DOC3, "test3", "c", 3, 2) + ", " +
            row(DOC4, "test4", "d", 0, 3) + "]"));

        result = service.getMetricsReport(startDate, endDate, null, null, null, null, null).toString();
        assertThat(result, equalTo("[" +
            row(DOC1, "test1", "a", 1, 0) + ", " +
            row(DOC2, "test2", "b", 2, 1) + ", " +
            row(DOC3, "test3", "c", 0, 2) + "]"));

        result = service.getMetricsReport(startDate, endDate, orderBy, null, null, null, null).toString();
        assertThat(result, equalTo("[" +
            row(DOC3, "test3", "c", 0, 2) + ", " +
            row(DOC1, "test1", "a", 1, 0) + ", " +
            row(DOC2, "test2", "b", 2, 1) + "]"));

        result = service.getMetricsReport(startDate, endDate, orderBy, ordering, null, null, null).toString();
        assertThat(result, equalTo("[" +
            row(DOC2, "test2", "b", 2, 1) + ", " +
            row(DOC1, "test1", "a", 1, 0) + ", " +
            row(DOC3, "test3", "c", 0, 2) + "]"));

        orderBy = "downloads";
        result = service.getMetricsReport(startDate, endDate, orderBy, ordering, null, null, null).toString();
        assertThat(result, equalTo("[" +
            row(DOC3, "test3", "c", 0, 2) + ", " +
            row(DOC2, "test2", "b", 2, 1) + ", " +
            row(DOC1, "test1", "a", 1, 0) + "]"));

        result = service.getMetricsReport(startDate, endDate, orderBy, ordering, recordType, null, null).toString();
        assertThat(result, equalTo("[" +
            row(DOC3, "test3", "c", 0, 2) + ", " +
            row(DOC1, "test1", "a", 1, 0) + "]"));

        result = service.getMetricsReport(startDate, endDate, orderBy, ordering, recordType, docId, null).toString();
        assertThat(result, equalTo("[" + row(DOC1, "test1", "a", 1, 0) + "]"));

        docId = DOC3;
        result = service.getMetricsReport(startDate, endDate, orderBy, ordering, recordType, docId, noOfRecords).toString();
        assertThat(result, equalTo("[" + row(DOC3, "test3", "c", 0, 2) + "]"));
    }

    /** A document ID pasted in upper case must still match: it is compared as a UUID. */
    @Test
    void reportDocumentFilterIgnoresCase() {
        //given a view of a lower-case document ID
        insert("view", 1721952000L, DOC1, 1, "test1", "a");

        //when the report is filtered on the ID in upper case
        val result = service.getMetricsReport(null, null, null, null, null, DOC1.toUpperCase(), null);

        //then the document is still found
        assertThat(result.toString(), equalTo("[" + row(DOC1, "test1", "a", 1, 0) + "]"));
    }

    /**
     * The document filter is an exact, indexable match, not a substring search, so part of
     * an ID — or a LIKE wildcard — matches nothing.
     */
    @Test
    void reportDocumentFilterIsAnExactMatch() {
        insert("view", 1721952000L, DOC1, 1, "test1", "a");

        assertThat(service.getMetricsReport(null, null, null, null, null, "abcd0001", null), is(empty()));
        assertThat(service.getMetricsReport(null, null, null, null, null, "_", null), is(empty()));
        assertThat(service.getMetricsReport(null, null, null, null, null, "%", null), is(empty()));
    }

    /**
     * The report always has a LIMIT, and PostgreSQL's grouping order is not defined, so a count ordering
     * is broken by document: a tie at the limit is decided the same way every time.
     */
    @Test
    void reportTiesAtTheLimitAreBrokenByDocument() {
        //given two documents with the same number of views, inserted in reverse document order
        insert("view", 1721952000L, DOC2, 1, "test2", "b");
        insert("view", 1721952000L, DOC1, 1, "test1", "a");

        //when ordered by views, descending, limited to one
        val result = service.getMetricsReport(null, null, "views", "descending", null, null, 1);

        //then the lower document wins the tie
        assertThat(result.toString(), equalTo("[" + row(DOC1, "test1", "a", 1, 0) + "]"));
    }

    /**
     * An unrecognised orderBy falls back to document order (ordering still applies); it must never reach
     * the ORDER BY %s. DOC1 has more views, so ordering by views descending would put it first.
     */
    @Test
    void reportUnknownOrderByFallsBackToDocumentOrder() {
        insert("view", 1721952000L, DOC1, 5, "test1", "a");
        insert("view", 1721952000L, DOC2, 1, "test2", "b");

        val result = service.getMetricsReport(null, null, "doc_title; DROP TABLE metrics.documents --",
            "descending", null, null, null);

        assertThat(result.toString(), equalTo("[" +
            row(DOC2, "test2", "b", 1, 0) + ", " + row(DOC1, "test1", "a", 5, 0) + "]"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM metrics.documents", Integer.class), is(2));
    }

    /**
     * With no noOfRecords (or a negative one) the report returns 100 rows, and it never returns more than
     * {@link MetricsService#MAX_REPORT_LIMIT}.
     */
    @Test
    void reportDefaultsToALimitOf100() {
        jdbc.execute("""
            WITH d AS (
                INSERT INTO metrics.documents (document_id, doc_title, record_type)
                SELECT gen_random_uuid(), 'bulk', 'dataset' FROM generate_series(1, 1001)
                RETURNING document_id
            )
            INSERT INTO metrics.metric_counts (document_id, metric_type, counted_on, amount)
            SELECT d.document_id, 'view', timestamptz '2024-07-26 00:00Z', 1 FROM d
            """);

        assertThat(service.getMetricsReport(null, null, null, null, null, null, null), hasSize(100));
        assertThat(service.getMetricsReport(null, null, null, null, null, null, -1), hasSize(100));
        assertThat(service.getMetricsReport(null, null, null, null, null, null, 101), hasSize(101));
        assertThat(service.getMetricsReport(null, null, null, null, null, null, Integer.MAX_VALUE), hasSize(MetricsService.MAX_REPORT_LIMIT));
    }

    /** A backslash can never turn a document filter into a match: it is not part of a valid ID. */
    @Test
    void reportDocumentFilterTreatsBackslashLiterally() {
        insert("view", 1721952000L, DOC1, 1, "test1", "a");

        assertThat(service.getMetricsReport(null, null, null, null, null, "\\a", null), is(empty()));
        assertThat(service.getMetricsReport(null, null, null, null, null, "abcd\\0001", null), is(empty()));
    }

    /**
     * endDate alone is exclusive, as MetricsReportController passes it: the start of the day after the last
     * day wanted. The day before it is included; the day starting exactly on it is not.
     */
    @Test
    void reportEndDateOnlyExcludesLaterDays() {
        insert("view", 1721952000L, DOC1, 1, "test1", "a");   // 26 July 2024
        insert("view", 1722038400L, DOC3, 3, "test3", "c");   // 27 July 2024, the last day wanted
        insert("view", 1722124800L, DOC2, 2, "test2", "b");   // 28 July 2024, starts on the bound

        val result = service.getMetricsReport(null, Instant.parse("2024-07-28T00:00:00Z"), null, null, null, null, null);

        assertThat(result.toString(), equalTo("[" + row(DOC1, "test1", "a", 1, 0) + ", "
            + row(DOC3, "test3", "c", 3, 0) + "]"));
    }

    /** startDate alone excludes a window that started before it, even if it ends after. */
    @Test
    void reportStartDateOnlyExcludesEarlierWindows() {
        insert("view", 1721952000L, DOC1, 1, "test1", "a");   // 26 July 2024
        insert("view", 1722038400L, DOC2, 2, "test2", "b");   // 27 July 2024

        val result = service.getMetricsReport(Instant.parse("2024-07-27T00:00:00Z"), null, null, null, null, null, null);

        assertThat(result.toString(), equalTo("[" + row(DOC2, "test2", "b", 2, 0) + "]"));
    }

    /** recordType IN on its own, with one value and with several; an empty list means no filter. */
    @Test
    void reportRecordTypeFilterOnItsOwn() {
        insert("view", 1721952000L, DOC1, 1, "test1", "dataset");
        insert("view", 1721952000L, DOC2, 1, "test2", "service");
        insert("view", 1721952000L, DOC3, 1, "test3", "aggregate");

        assertThat(service.getMetricsReport(null, null, null, null, List.of("service"), null, null).toString(),
            equalTo("[" + row(DOC2, "test2", "service", 1, 0) + "]"));
        assertThat(service.getMetricsReport(null, null, null, null, List.of("dataset", "aggregate"), null, null).toString(),
            equalTo("[" + row(DOC1, "test1", "dataset", 1, 0) + ", " + row(DOC3, "test3", "aggregate", 1, 0) + "]"));
        assertThat(service.getMetricsReport(null, null, null, null, List.of(), null, null), hasSize(3));
        assertThat(service.getMetricsReport(null, null, null, null, List.of("nonexistent"), null, null), is(empty()));
    }

    /** Ordering is ascending unless it is exactly "descending". */
    @Test
    void reportOrderingIsAscendingUnlessDescending() {
        insert("download", 1721952000L, DOC1, 5, "test1", "a");
        insert("download", 1721952000L, DOC2, 1, "test2", "b");

        val expected = "[" + row(DOC2, "test2", "b", 0, 1) + ", " + row(DOC1, "test1", "a", 0, 5) + "]";
        assertThat(service.getMetricsReport(null, null, "downloads", null, null, null, null).toString(), equalTo(expected));
        assertThat(service.getMetricsReport(null, null, "downloads", "ascending", null, null, null).toString(), equalTo(expected));
        assertThat(service.getMetricsReport(null, null, "downloads", "DESC", null, null, null).toString(), equalTo(expected));
    }

    /** A limit of zero is honoured (returns nothing), not treated as "no limit". */
    @Test
    void reportLimitOfZeroReturnsNothing() {
        insert("view", 1721952000L, DOC1, 1, "test1", "a");

        assertThat(service.getMetricsReport(null, null, null, null, null, null, 0), is(empty()));
    }

    /** Every filter at once: each bound parameter has the type PostgreSQL expects in its position. */
    @Test
    void reportAppliesEveryFilterTogether() {
        insert("view", 1721952000L, DOC1, 4, "test1", "a");      // in range, type a
        insert("download", 1721952000L, DOC1, 1, "test1", "a");
        insert("view", 1721952000L, DOC2, 9, "test2", "b");      // wrong type
        insert("view", 1722124800L, DOC3, 9, "test3", "a");      // out of range
        insert("view", 1721952000L, DOC4, 2, "test4", "a");      // in range, type a, other document

        val result = service.getMetricsReport(
            Instant.parse("2024-07-26T00:00:00Z"), Instant.parse("2024-07-27T23:59:59Z"),
            "views", "descending", List.of("a"), DOC1, 5);

        assertThat(result.toString(), equalTo("[" + row(DOC1, "test1", "a", 4, 1) + "]"));
    }

    // ---------------------------------------------------------------- write path

    /**
     * The write is schema-qualified, so it must land in {@code metrics} whatever the connection's
     * {@code search_path} is: a pool or role with a different default schema must not send the hourly
     * insert somewhere else, or make it fail an hour after startup.
     */
    @SneakyThrows
    @Test
    void writesLandInTheMetricsSchemaWhateverTheSearchPath() {
        //given connections whose search_path does not include metrics
        val elsewhere = new AbstractDataSource() {
            @Override
            public Connection getConnection() throws SQLException {
                val connection = postgresDataSource.getConnection();
                try (val statement = connection.createStatement()) {
                    statement.execute("SET search_path TO pg_catalog");
                }
                return connection;
            }

            @Override
            public Connection getConnection(String username, String password) throws SQLException {
                return getConnection();
            }
        };
        val writer = new JDBCMetricsService(elsewhere, documentRepository, new SimpleMeterRegistry());
        assertThat(writer.ensureSchema(), is(true));
        doc.setTitle("search path title");
        doc.setType("dataset");
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);

        //when
        writer.recordView(TEST_DOCUMENT, TEST_IP1);
        writer.recordDownload(TEST_DOCUMENT, TEST_IP2);
        writer.syncDB();

        //then both rows, and the document row, are in metrics, readable through the same service
        assertThat(getDocumentsAndAmounts("view"), contains(contains(TEST_DOCUMENT, 1)));
        assertThat(getDocumentsAndAmounts("download"), contains(contains(TEST_DOCUMENT, 1)));
        assertThat(getTitleAndType(), contains(contains("search path title", "dataset")));
        assertThat(writer.totalViews(TEST_DOCUMENT), is(1));
    }

    // ---------------------------------------------------------------- recordView concurrent with syncDB

    /**
     * {@code syncDB} reads every record from the repository (network I/O) while it writes. A record page
     * calling {@code recordView} meanwhile must not wait for that I/O, and its view must not be lost: it
     * belongs to the next window.
     */
    @SneakyThrows
    @Test
    void recordViewIsNotBlockedWhileASyncIsReadingTheRepository() {
        //given a sync stuck reading the repository
        val readStarted = new CountDownLatch(1);
        val releaseRead = new CountDownLatch(1);
        given(documentRepository.read(anyString())).willAnswer(invocation -> {
            if (DOC1.equals(invocation.getArgument(0))) {
                readStarted.countDown();
                assertThat(releaseRead.await(30, TimeUnit.SECONDS), is(true));
            }
            return doc;
        });
        service.recordView(DOC1, TEST_IP1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            val sync = executor.submit(service::syncDB);
            assertThat(readStarted.await(10, TimeUnit.SECONDS), is(true));

            //when a page records views and downloads during the sync
            val recorded = executor.submit(() -> {
                service.recordView(DOC2, TEST_IP1);
                service.recordView(DOC1, TEST_IP2);
                service.recordDownload(DOC2, TEST_IP1);
            });

            //then it completes while the sync is still blocked
            recorded.get(5, TimeUnit.SECONDS);
            assertThat(sync.isDone(), is(false));
            releaseRead.countDown();
            sync.get(30, TimeUnit.SECONDS);
        } finally {
            releaseRead.countDown();
            executor.shutdownNow();
        }

        //and the views recorded during it are written by the next sync, not lost or folded into this one
        assertThat(getDocumentsAndAmounts("view"), contains(contains(DOC1, 1)));
        service.syncDB();
        assertThat(service.totalViews(DOC1), is(2));
        assertThat(service.totalViews(DOC2), is(1));
        assertThat(service.totalDownloads(DOC2), is(1));
    }

    /** Views recorded from many threads while syncs run are each written exactly once. */
    @SneakyThrows
    @Test
    void concurrentViewsAndSyncsLoseAndDuplicateNothing() {
        //given
        given(documentRepository.read(anyString())).willReturn(doc);
        val threads = 8;
        val viewsPerThread = 250;
        val running = new AtomicBoolean(true);
        ExecutorService executor = Executors.newFixedThreadPool(threads + 1);
        try {
            val syncer = executor.submit(() -> {
                while (running.get()) {
                    service.syncDB();
                }
            });

            //when every thread records distinct IPs against one document
            val start = new CountDownLatch(1);
            val recorders = IntStream.range(0, threads).mapToObj(t -> executor.submit(() -> {
                start.await();
                for (int i = 0; i < viewsPerThread; i++) {
                    service.recordView(TEST_DOCUMENT, "10.%d.%d.%d".formatted(t, i / 256, i % 256));
                }
                return null;
            })).toList();
            start.countDown();
            for (val recorder : recorders) {
                recorder.get(60, TimeUnit.SECONDS);
            }
            running.set(false);
            syncer.get(60, TimeUnit.SECONDS);
        } finally {
            running.set(false);
            executor.shutdownNow();
        }
        service.syncDB();

        //then the windows add up to exactly one view per distinct IP
        assertThat(service.totalViews(TEST_DOCUMENT), is(threads * viewsPerThread));
    }

    // ---------------------------------------------------------------- shutdown flush

    /** Counts recorded since the last hourly sync must be written at shutdown. */
    @SneakyThrows
    @Test
    void shutdownFlushWritesCountsAccumulatedSinceTheLastSync() {
        //given a service that has synced once, then recorded more activity
        val bootedAt = Instant.parse("2026-10-19T09:00:00Z");
        val clock = new MutableClock(bootedAt);
        val freshService = new JDBCMetricsService(dataSource, documentRepository, clock, new SimpleMeterRegistry());
        freshService.setShutdownFlushTimeoutMillis(8_000);
        assertThat(freshService.ensureSchema(), is(true));
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        freshService.recordView(TEST_DOCUMENT, TEST_IP1);
        clock.advance(Duration.ofHours(1));
        freshService.syncDB();
        freshService.recordView(TEST_DOCUMENT, TEST_IP1);
        freshService.recordView(TEST_DOCUMENT, TEST_IP2);
        freshService.recordDownload(TEST_DOCUMENT, TEST_IP1);

        //when the context closes 20 minutes into the next window
        clock.advance(Duration.ofMinutes(20));
        freshService.flushOnShutdown();

        //then the partial window was added to that day's row rather than dropped
        assertThat(getWindows("view"), contains(day("2026-10-19")));
        assertThat(getWindows("download"), contains(day("2026-10-19")));
        assertThat(getDocumentsAndAmounts("view"), contains(contains(TEST_DOCUMENT, 3)));
        assertThat(freshService.totalViews(TEST_DOCUMENT), equalTo(3));
        assertThat(freshService.totalDownloads(TEST_DOCUMENT), equalTo(1));
    }

    /** The common case at shutdown is a clean map; it must not cost a connection to the database. */
    @Test
    void shutdownFlushWithNothingPendingDoesNotTouchTheDatabase() {
        //given nothing recorded since the last sync
        service.setShutdownFlushTimeoutMillis(8_000);
        val attemptsBefore = dataSource.connectionAttempts();

        //when
        service.flushOnShutdown();

        //then
        assertThat(dataSource.connectionAttempts(), is(attemptsBefore));
        verifyNoInteractions(documentRepository);
    }

    /**
     * Against a slow database the flush must give up before the grace period runs out and the pod is
     * SIGKILLed, and must stop between documents, never mid-row.
     */
    @SneakyThrows
    @Test
    void shutdownFlushStopsStartingWritesOnceItsBudgetIsSpent() {
        //given three documents pending, each slower to read than the whole budget
        List.of(DOC1, DOC2, DOC3).forEach(d -> service.recordView(d, TEST_IP1));
        given(documentRepository.read(anyString())).willAnswer(invocation -> {
            Thread.sleep(150);
            return doc;
        });
        service.setShutdownFlushTimeoutMillis(100);

        //when
        service.flushOnShutdown();

        //then the first was written, and nothing was started after the deadline
        verify(documentRepository, times(1)).read(anyString());
        assertThat(getDocumentsAndAmounts("view"), hasSize(1));
    }

    /** Never throws: a broken metrics database must not interfere with destroying the rest of the context. */
    @Test
    void shutdownFlushAgainstAnUnreachableDatabaseDoesNotThrow() {
        //given a service whose database has been down since it started
        val severed = new SeverableDataSource(postgresDataSource);
        severed.sever();
        val startingService = new JDBCMetricsService(severed, documentRepository, new SimpleMeterRegistry());
        startingService.setShutdownFlushTimeoutMillis(8_000);
        startingService.recordView(TEST_DOCUMENT, TEST_IP1);

        //when / then
        startingService.flushOnShutdown();
        verifyNoInteractions(documentRepository);
    }

    /** The property has no in-code default, so a nonsense value must stop startup rather than drop every count. */
    @Test
    void shutdownFlushTimeoutMustBePositive() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
            () -> service.setShutdownFlushTimeoutMillis(0));
    }

    // ---------------------------------------------------------------- monitoring

    @Test
    void schemaReadyGaugeIsOneOnceTheSchemaIsMigrated() {
        //given
        val registry = new SimpleMeterRegistry();
        val monitored = new JDBCMetricsService(dataSource, documentRepository, Clock.systemUTC(), registry);
        assertThat(gauge(registry, "catalogue.metrics.schema.ready"), is(0.0));

        //when
        monitored.ensureSchema();

        //then
        assertThat(gauge(registry, "catalogue.metrics.schema.ready"), is(1.0));
    }

    @Test
    void schemaReadyGaugeStaysZeroWhileTheDatabaseIsUnreachable() {
        //given
        val severed = new SeverableDataSource(postgresDataSource);
        severed.sever();
        val registry = new SimpleMeterRegistry();
        val monitored = new JDBCMetricsService(severed, documentRepository, Clock.systemUTC(), registry);

        //when
        monitored.initialiseSchemaOnStartup();

        //then
        assertThat(gauge(registry, "catalogue.metrics.schema.ready"), is(0.0));
    }

    @SneakyThrows
    @Test
    void lastSuccessfulSyncIsSetByACompleteSync() {
        //given
        val clock = new MutableClock(Instant.parse("2026-11-11T09:00:00Z"));
        val registry = new SimpleMeterRegistry();
        val monitored = new JDBCMetricsService(dataSource, documentRepository, clock, registry);
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        monitored.recordView(TEST_DOCUMENT, TEST_IP1);
        assertThat(gauge(registry, "catalogue.metrics.last.successful.sync"), is(0.0));

        //when
        clock.advance(Duration.ofHours(1));
        monitored.syncDB();

        //then
        assertThat(gauge(registry, "catalogue.metrics.last.successful.sync"),
            is((double) Instant.parse("2026-11-11T10:00:00Z").getEpochSecond()));
    }

    @Test
    void lastSuccessfulSyncIsNotSetWhenTheDatabaseIsUnreachable() {
        //given
        val severed = new SeverableDataSource(postgresDataSource);
        severed.sever();
        val registry = new SimpleMeterRegistry();
        val monitored = new JDBCMetricsService(severed, documentRepository, Clock.systemUTC(), registry);
        monitored.recordView(TEST_DOCUMENT, TEST_IP1);

        //when
        monitored.syncDB();

        //then
        assertThat(gauge(registry, "catalogue.metrics.last.successful.sync"), is(0.0));
    }

    @SneakyThrows
    @Test
    void writtenRecordsAreCountedPerType() {
        //given
        val registry = new SimpleMeterRegistry();
        val monitored = new JDBCMetricsService(dataSource, documentRepository, Clock.systemUTC(), registry);
        given(documentRepository.read(anyString())).willReturn(doc);
        monitored.recordView(TEST_DOCUMENT, TEST_IP1);
        monitored.recordView(OTHER_DOCUMENT, TEST_IP1);
        monitored.recordDownload(TEST_DOCUMENT, TEST_IP1);

        //when
        monitored.syncDB();

        //then one record per document and type
        assertThat(records(registry, "view", "written"), is(2.0));
        assertThat(records(registry, "download", "written"), is(1.0));
        assertThat(records(registry, "view", "failed"), is(0.0));
    }

    @SneakyThrows
    @Test
    void failedWritesAreCountedAndTheSyncIsNotSuccessful() {
        //given the schema is ready, then the database goes away
        val severed = new SeverableDataSource(postgresDataSource);
        val registry = new SimpleMeterRegistry();
        val monitored = new JDBCMetricsService(severed, documentRepository, Clock.systemUTC(), registry);
        assertThat(monitored.ensureSchema(), is(true));
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(doc);
        monitored.recordView(TEST_DOCUMENT, TEST_IP1);
        severed.sever();

        //when
        monitored.syncDB();

        //then
        assertThat(records(registry, "view", "failed"), is(1.0));
        assertThat(records(registry, "view", "written"), is(0.0));
        assertThat(gauge(registry, "catalogue.metrics.last.successful.sync"), is(0.0));
    }

    @Test
    void recordCountersExistAtZeroFromStartup() {
        //given
        val registry = new SimpleMeterRegistry();

        //when
        new JDBCMetricsService(dataSource, documentRepository, Clock.systemUTC(), registry);

        //then every type x result series exists before any sync, so increase()/rate() see the first change
        for (val type : List.of("view", "download")) {
            for (val result : List.of("written", "failed")) {
                assertThat(type + "/" + result,
                    registry.get("catalogue.metrics.records").tag("type", type).tag("result", result).counter().count(),
                    is(0.0));
            }
        }
    }

    @Test
    void schemaReadyGaugeDoesNotTrackReachability() {
        //given the schema is migrated, then the database goes away
        val severed = new SeverableDataSource(postgresDataSource);
        val registry = new SimpleMeterRegistry();
        val monitored = new JDBCMetricsService(severed, documentRepository, Clock.systemUTC(), registry);
        assertThat(monitored.ensureSchema(), is(true));

        //when
        severed.sever();

        //then documented behaviour: "migrated since startup", not "reachable"
        assertThat(gauge(registry, "catalogue.metrics.schema.ready"), is(1.0));
    }

    @Test
    void aQuietSyncAdvancesLastSuccessfulSyncWhenTheDatabaseIsReachable() {
        //given nothing recorded
        val clock = new MutableClock(Instant.parse("2026-11-11T09:00:00Z"));
        val registry = new SimpleMeterRegistry();
        val monitored = new JDBCMetricsService(dataSource, documentRepository, clock, registry);
        assertThat(monitored.ensureSchema(), is(true));

        //when
        clock.advance(Duration.ofHours(1));
        monitored.syncDB();

        //then
        assertThat(gauge(registry, "catalogue.metrics.last.successful.sync"),
            is((double) Instant.parse("2026-11-11T10:00:00Z").getEpochSecond()));
    }

    @Test
    void aQuietSyncDoesNotAdvanceLastSuccessfulSyncWhenTheDatabaseIsUnreachable() {
        //given the schema is ready, then the database goes away, and nothing is recorded
        val severed = new SeverableDataSource(postgresDataSource);
        val registry = new SimpleMeterRegistry();
        val monitored = new JDBCMetricsService(severed, documentRepository, Clock.systemUTC(), registry);
        assertThat(monitored.ensureSchema(), is(true));
        severed.sever();

        //when
        monitored.syncDB();

        //then
        assertThat(gauge(registry, "catalogue.metrics.last.successful.sync"), is(0.0));
    }

    @SneakyThrows
    @Test
    void aSyncThatWritesNothingForUnknownRecordsDoesNotAdvanceLastSuccessfulSyncWhenTheDatabaseIsUnreachable() {
        //given the schema is ready, only an unknown record was viewed, then the database goes away
        val severed = new SeverableDataSource(postgresDataSource);
        val registry = new SimpleMeterRegistry();
        val monitored = new JDBCMetricsService(severed, documentRepository, Clock.systemUTC(), registry);
        assertThat(monitored.ensureSchema(), is(true));
        given(documentRepository.read(TEST_DOCUMENT)).willReturn(null);
        monitored.recordView(TEST_DOCUMENT, TEST_IP1);
        severed.sever();

        //when
        monitored.syncDB();

        //then
        assertThat(gauge(registry, "catalogue.metrics.last.successful.sync"), is(0.0));
    }

    @SneakyThrows
    @Test
    void syncRunsOnTheConfiguredInterval() {
        //given the scheduled sync
        val scheduled = JDBCMetricsService.class.getMethod("syncDB").getAnnotation(Scheduled.class);

        //then it follows metrics.sync.interval-millis rather than a hard-coded delay: each window dedupes
        //views/downloads by IP, so a shorter interval inflates the counts, not just how often they are written
        assertThat(scheduled.initialDelayString(), is("${metrics.sync.interval-millis}"));
        assertThat(scheduled.fixedDelayString(), is("${metrics.sync.interval-millis}"));
    }

    private static double gauge(MeterRegistry registry, String name) {
        return registry.get(name).gauge().value();
    }

    private static double records(MeterRegistry registry, String type, String result) {
        return registry.get("catalogue.metrics.records").tag("type", type).tag("result", result).counter().count();
    }

    // ---------------------------------------------------------------- helpers

    /** What GitDocumentRepository.read throws for a record that does not exist. */
    private static DocumentRepositoryException notFound(String id) {
        return new DocumentRepositoryException("Cannot read file: " + id, new GitFileNotFoundException("no such file"));
    }

    private static String envOr(String name, String fallback) {
        val value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    /** The CI service container may still be initialising; retry for up to 60s before failing. */
    @SneakyThrows
    private static void awaitConnection(DataSource ds, String url) {
        val deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        SQLException last;
        do {
            try (Connection ignored = ds.getConnection()) {
                return;
            } catch (SQLException e) {
                last = e;
                Thread.sleep(1000);
            }
        } while (System.nanoTime() < deadline);
        throw new IllegalStateException("Cannot connect to " + url + ": " + last.getMessage(), last);
    }

    private List<List<Object>> getDocumentsAndAmounts(String metricType) {
        return jdbc.query(
            "SELECT document_id::text, amount FROM metrics.metric_counts WHERE metric_type = ? ORDER BY id",
            (rs, i) -> List.<Object>of(rs.getString(1), rs.getInt(2)), metricType);
    }

    /** counted_on of each row, in epoch seconds. */
    private List<Long> getWindows(String metricType) {
        return jdbc.query("""
                SELECT floor(extract(epoch FROM counted_on))::bigint
                FROM metrics.metric_counts WHERE metric_type = ? ORDER BY counted_on
                """,
            (rs, i) -> rs.getLong(1), metricType);
    }

    /** counted_on of the daily row for {@code isoDate}, in epoch seconds. */
    private static Long day(String isoDate) {
        return java.time.LocalDate.parse(isoDate).atStartOfDay().toEpochSecond(ZoneOffset.UTC);
    }

    private List<List<Object>> getTitleAndType() {
        return jdbc.query("SELECT doc_title, record_type FROM metrics.documents",
            (rs, i) -> List.<Object>of(rs.getString(1), rs.getString(2)));
    }

    /** One daily row on the UTC day starting at {@code day} (epoch seconds, 00:00:00 UTC). */
    private void insert(String metricType, long day, String document, int amount, String title, String type) {
        val id = UUID.fromString(document);
        jdbc.update("INSERT INTO metrics.documents (document_id, doc_title, record_type) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
            id, title, type);
        jdbc.update("INSERT INTO metrics.metric_counts (document_id, metric_type, counted_on, amount) VALUES (?, ?, ?, ?)",
            id, metricType, at(day), amount);
    }

    private void seedBackgroundRows() {
        jdbc.execute("""
            WITH d AS (
                INSERT INTO metrics.documents (document_id, doc_title, record_type)
                SELECT gen_random_uuid(), 'background', 'dataset' FROM generate_series(1, 200)
                RETURNING document_id
            )
            INSERT INTO metrics.metric_counts (document_id, metric_type, counted_on, amount)
            SELECT d.document_id, t.metric_type, ts, 1
            FROM d
            CROSS JOIN (VALUES ('view'), ('download')) AS t(metric_type)
            CROSS JOIN generate_series(timestamptz '2024-01-01', timestamptz '2024-01-02', interval '1 hour') AS ts
            """);
    }

    private List<String> primaryKeyColumns(String table) {
        return jdbc.queryForList("""
            SELECT a.attname FROM pg_index i
            JOIN pg_attribute a ON a.attrelid = i.indrelid AND a.attnum = ANY (i.indkey)
            WHERE i.indrelid = ?::regclass AND i.indisprimary
            """, String.class, "metrics." + table);
    }

    /** EXPLAIN on one connection with seq scans off, so a tiny table cannot hide a missing index. */
    private String explain(String sql, Object... args) {
        return jdbc.execute((ConnectionCallback<String>) connection -> {
            try (val statement = connection.createStatement()) {
                statement.execute("SET enable_seqscan = off");
            }
            try {
                val single = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
                return String.join("\n", single.queryForList("EXPLAIN " + sql, String.class, args));
            } finally {
                try (val statement = connection.createStatement()) {
                    statement.execute("RESET enable_seqscan");
                }
            }
        });
    }

    private static OffsetDateTime at(long epochSecond) {
        return Instant.ofEpochSecond(epochSecond).atOffset(ZoneOffset.UTC);
    }

    private static String row(String document, String title, String type, int views, int downloads) {
        return "{document=%s, docTitle=%s, recordType=%s, views=%d, downloads=%d}"
            .formatted(document, title, type, views, downloads);
    }

    private static MetadataDocument document(String title, String type) {
        MetadataDocument document = new GeminiDocument();
        document.setTitle(title);
        document.setType(type);
        return document;
    }

    /** A clock the test moves by hand, so window timestamps can be asserted exactly. */
    private static class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /**
     * The report runs with its own, longer network timeout, but the connection goes back to the pool
     * with its own (the pool's 10s socketTimeout), which the record-page lookups rely on.
     */
    @Test
    @SneakyThrows
    void reportPutsTheConnectionsNetworkTimeoutBack() {
        insert("view", 1722038400L, 1722124799L, DOC1, 1, "test1", "a");
        Connection connection = postgresDataSource.getConnection();
        try {
            connection.setNetworkTimeout(Runnable::run, 10_000);
            JDBCMetricsService single = new JDBCMetricsService(
                new SingleConnectionDataSource(connection, true), documentRepository, new SimpleMeterRegistry());

            assertThat(single.getMetricsReport(null, null, null, null, null, null, null), hasSize(1));

            assertThat(connection.getNetworkTimeout(), is(10_000));
        } finally {
            connection.close();
        }
    }

    /** A failed report still puts the network timeout back, and its own exception is the one thrown. */
    @Test
    @SneakyThrows
    void reportPutsTheNetworkTimeoutBackWhenTheQueryFails() {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        SQLException failure = new SQLException("canceling statement due to statement timeout");
        given(connection.getNetworkTimeout()).willReturn(10_000);
        given(connection.prepareStatement(anyString())).willReturn(statement);
        given(statement.executeQuery()).willThrow(failure);

        SQLException thrown = assertThrows(SQLException.class,
            () -> JDBCMetricsService.runReport(connection, "SELECT 1", new Object[0]));

        assertThat(thrown, sameInstance(failure));
        verify(connection).setNetworkTimeout(any(), eq((int) JDBCMetricsService.REPORT_NETWORK_TIMEOUT.toMillis()));
        verify(connection).setNetworkTimeout(any(), eq(10_000));
    }

    /**
     * When the network timeout fires pgjdbc closes the connection, so putting the timeout back fails too;
     * that must not replace the report's exception, which is the real cause.
     */
    @Test
    @SneakyThrows
    void reportKeepsTheQueryFailureWhenTheTimeoutCannotBePutBack() {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        SQLException failure = new SQLException("An I/O error occurred while sending to the backend.");
        given(connection.getNetworkTimeout()).willReturn(10_000);
        given(connection.prepareStatement(anyString())).willReturn(statement);
        given(statement.executeQuery()).willThrow(failure);
        doNothing().doThrow(new SQLException("This connection has been closed."))
            .when(connection).setNetworkTimeout(any(), anyInt());

        SQLException thrown = assertThrows(SQLException.class,
            () -> JDBCMetricsService.runReport(connection, "SELECT 1", new Object[0]));

        assertThat(thrown, sameInstance(failure));
    }

    /** PostgreSQL is asked to cancel the report itself, before the longer network timeout gives up on it. */
    @Test
    @SneakyThrows
    void reportSetsItsQueryTimeout() {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet rs = mock(ResultSet.class);
        given(connection.prepareStatement(anyString())).willReturn(statement);
        given(statement.executeQuery()).willReturn(rs);

        JDBCMetricsService.runReport(connection, "SELECT 1", new Object[0]);

        verify(statement).setQueryTimeout((int) JDBCMetricsService.REPORT_QUERY_TIMEOUT.toSeconds());
    }

    @Test
    void reportNetworkTimeoutIsAboveItsQueryTimeout() {
        // So a slow report is cancelled by PostgreSQL, leaving the connection usable
        assertThat(JDBCMetricsService.REPORT_NETWORK_TIMEOUT.compareTo(JDBCMetricsService.REPORT_QUERY_TIMEOUT),
            greaterThan(0));
    }

    /**
     * Pass-through to the database until {@link #sever()} is called, after which every connection attempt
     * fails as it would against an unreachable host or an exhausted pool.
     */
    private static class SeverableDataSource extends AbstractDataSource {
        private final DataSource delegate;
        private volatile boolean severed;
        private int connectionAttempts;

        SeverableDataSource(DataSource delegate) {
            this.delegate = delegate;
        }

        void sever() {
            this.severed = true;
        }

        void restore() {
            this.severed = false;
        }

        int connectionAttempts() {
            return connectionAttempts;
        }

        @Override
        public Connection getConnection() throws SQLException {
            connectionAttempts++;
            if (severed) {
                throw new SQLException("Connection to metrics database refused");
            }
            return delegate.getConnection();
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            connectionAttempts++;
            if (severed) {
                throw new SQLException("Connection to metrics database refused");
            }
            return delegate.getConnection(username, password);
        }
    }
}

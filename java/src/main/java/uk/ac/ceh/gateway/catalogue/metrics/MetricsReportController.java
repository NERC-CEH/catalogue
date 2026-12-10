package uk.ac.ceh.gateway.catalogue.metrics;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.security.access.annotation.Secured;
import org.springframework.web.bind.annotation.*;
import uk.ac.ceh.gateway.catalogue.controllers.DocumentController;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

/**
 * Views and downloads report across all documents.
 *
 * <p>Unlike the per-document counters, this aggregates across the whole metrics table, so it is
 * restricted to system admins (same gate as {@code MaintenanceController}/{@code SparqlController}),
 * its row count is at most {@link MetricsService#MAX_REPORT_LIMIT}, and {@code docId} is an exact
 * document ID so it can use the primary-key index.</p>
 *
 * <p>The page ({@code text/html}) is sent straight away, without running the report. On its first
 * load (no search parameters) its form shows the page's own defaults, set in {@code metrics.ftlh},
 * and once loaded the page fetches the report as JSON for exactly what the form shows. So the page's
 * defaults and the server's are independent: each page (catalogue/template) can have its own.</p>
 *
 * <p>The report ({@code application/json}) with no search parameters at all uses the server's
 * {@linkplain MetricsReportCriteria#defaults defaults}, for callers other than the page. Otherwise the
 * parameters are validated by {@link MetricsReportCriteria#parse} (all but select field), and one that
 * breaks a rule is rejected with 400 Bad Request, with the same message the report form shows.</p>
 */
@Profile("metrics")
@RestController
@RequestMapping("/{catalogue}/metrics")
@Secured(DocumentController.MAINTENANCE_ROLE)
public class MetricsReportController {

    private final MetricsService metricsService;
    private final Clock clock;

    @Autowired
    public MetricsReportController(MetricsService metricsService) {
        this(metricsService, Clock.systemUTC());
    }

    /** For tests, which need to control "today" for the default date range. */
    MetricsReportController(MetricsService metricsService, Clock clock) {
        this.metricsService = metricsService;
        this.clock = clock;
    }

    /**
     * The page, sent without running the report so it shows at once. With no search parameters the
     * form shows the page's own defaults (from {@code metrics.ftlh}, not the server's); otherwise it
     * shows the validated parameters. MetricsReportForm.js then fetches the report for what the form
     * shows ({@link #getMetricsReportData}).
     */
    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public MetricsReportModel getMetricsReportPage(
        @RequestParam(required = false) String startDate,
        @RequestParam(required = false) String endDate,
        @RequestParam(required = false) String orderBy,
        @RequestParam(required = false) String ordering,
        @RequestParam(required = false) List<String> recordType,
        @RequestParam(required = false) String docId,
        @RequestParam(required = false) String noOfRecords,
        @PathVariable String catalogue
    ) {
        MetricsReportModel model = new MetricsReportModel(catalogue,
            MetricsReportCriteria.parse(startDate, endDate, orderBy, ordering, recordType, docId, noOfRecords),
            null);
        model.setFirstLoad(isFirstLoad(startDate, endDate, orderBy, ordering, recordType, docId, noOfRecords));
        model.setToday(LocalDate.now(clock).toString());
        return model;
    }

    /** The report's rows: fetched by the page once loaded, and by every search. */
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public MetricsReportModel getMetricsReportData(
        @RequestParam(required = false) String startDate,
        @RequestParam(required = false) String endDate,
        @RequestParam(required = false) String orderBy,
        @RequestParam(required = false) String ordering,
        @RequestParam(required = false) List<String> recordType,
        @RequestParam(required = false) String docId,
        @RequestParam(required = false) String noOfRecords,
        @PathVariable String catalogue
    ) {
        MetricsReportCriteria criteria = isFirstLoad(startDate, endDate, orderBy, ordering, recordType, docId, noOfRecords)
            ? MetricsReportCriteria.defaults(LocalDate.now(clock))
            : MetricsReportCriteria.parse(startDate, endDate, orderBy, ordering, recordType, docId, noOfRecords);

        return new MetricsReportModel(catalogue, criteria, metricsService.getMetricsReport(
            criteria.getStartInstant(), criteria.getEndInstant(), criteria.getOrderBy(), criteria.getOrdering(),
            criteria.getRecordType().isEmpty() ? null : criteria.getRecordType(),
            criteria.getDocId(), criteria.getNoOfRecords()));
    }

    /** No search parameters at all, as opposed to some given empty (which means "no filter"). */
    private static boolean isFirstLoad(
        String startDate, String endDate, String orderBy, String ordering,
        List<String> recordType, String docId, String noOfRecords
    ) {
        return recordType == null
            && Stream.of(startDate, endDate, orderBy, ordering, docId, noOfRecords).allMatch(p -> p == null);
    }
}

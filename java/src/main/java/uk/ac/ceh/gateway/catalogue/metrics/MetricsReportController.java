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
 * <p>A request with no search parameters at all (the page's first load) searches the
 * {@linkplain MetricsReportCriteria#defaults defaults}: the last year, most downloaded first, as the
 * form shows. Otherwise the parameters are validated by {@link MetricsReportCriteria#parse} (all but
 * select field), and one that breaks a rule is rejected with 400 Bad Request,
 * with the same message the report form shows.</p>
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

    @GetMapping(produces = {MediaType.TEXT_HTML_VALUE, MediaType.APPLICATION_JSON_VALUE})
    public MetricsReportModel getMetricsReport(
        @RequestParam(required = false) String startDate,
        @RequestParam(required = false) String endDate,
        @RequestParam(required = false) String orderBy,
        @RequestParam(required = false) String ordering,
        @RequestParam(required = false) List<String> recordType,
        @RequestParam(required = false) String docId,
        @RequestParam(required = false) String noOfRecords,
        @PathVariable String catalogue
    ) {
        boolean firstLoad = recordType == null
            && Stream.of(startDate, endDate, orderBy, ordering, docId, noOfRecords).allMatch(p -> p == null);

        MetricsReportCriteria criteria = firstLoad
            ? MetricsReportCriteria.defaults(LocalDate.now(clock))
            : MetricsReportCriteria.parse(startDate, endDate, orderBy, ordering, recordType, docId, noOfRecords);

        return new MetricsReportModel(catalogue, criteria, metricsService.getMetricsReport(
            criteria.getStartInstant(), criteria.getEndInstant(), criteria.getOrderBy(), criteria.getOrdering(),
            criteria.getRecordType().isEmpty() ? null : criteria.getRecordType(),
            criteria.getDocId(), criteria.getNoOfRecords()));
    }
}

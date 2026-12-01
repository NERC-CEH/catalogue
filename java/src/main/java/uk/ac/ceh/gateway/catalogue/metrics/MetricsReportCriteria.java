package uk.ac.ceh.gateway.catalogue.metrics;

import lombok.Value;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The validated search criteria of the metrics report, also used by {@code metrics.ftlh} to show
 * the form as it was searched (so the page's first load shows the defaults it actually applied).
 *
 * <p>Every rule here is repeated by {@code MetricsReportForm.js}, with the same messages, so an
 * error looks the same whether the form or the server catches it. A value that breaks a rule is a
 * 400 Bad Request and runs no query.</p>
 */
@Value
public class MetricsReportCriteria {

    /** A document ID is a UUID, e.g. dcfc2081-f42c-4238-93dd-2ce64438b3ea. */
    static final Pattern DOC_ID_PATTERN =
        Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", Pattern.CASE_INSENSITIVE);
    /** yyyy-MM-dd with exactly 4 digits of year, so a 5- or 6-digit year is rejected. */
    private static final Pattern DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern WHOLE_NUMBER = Pattern.compile("^\\d+$");

    /** The same range as the date inputs' min and max in metrics.ftlh. */
    public static final LocalDate MIN_DATE = LocalDate.of(1000, 1, 1);
    public static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);

    public static final Set<String> ORDER_BY_VALUES = Set.of("docId", "downloads", "views");
    public static final Set<String> ORDERING_VALUES = Set.of("ascending", "descending");
    public static final Set<String> RECORD_TYPES = Set.of("dataset", "nonGeographicDataset", "model", "software");

    public static final String DEFAULT_ORDER_BY = "downloads";
    public static final String DEFAULT_ORDERING = "descending";
    public static final int DEFAULT_YEARS = 1;

    // Same wording as MetricsReportForm.js
    static final String DOC_ID_ERROR = "Enter a valid document ID, e.g. dcfc2081-f42c-4238-93dd-2ce64438b3ea";
    static final String START_DATE_ERROR = "Enter a valid From date";
    static final String END_DATE_ERROR = "Enter a valid To date";
    static final String DATE_ORDER_ERROR = "Enter a To date that is on or after the From date";
    static final String ORDER_BY_ERROR = "Choose to order by Document ID, Downloads or Views";
    static final String ORDERING_ERROR = "Choose Ascending or Descending ordering";
    static final String RECORD_TYPE_ERROR = "Choose only Dataset, Dataset (non geographic), Model or Software";
    static final String NO_OF_RECORDS_ERROR =
        "Enter a whole number of documents from 1 to " + MetricsService.MAX_REPORT_LIMIT;

    @Nullable LocalDate startDate;
    @Nullable LocalDate endDate;
    @Nullable String orderBy;
    @Nullable String ordering;
    List<String> recordType;
    @Nullable String docId;
    int noOfRecords;

    /** What the page searches on its first load: the last year, most downloaded first. */
    public static MetricsReportCriteria defaults(LocalDate today) {
        return new MetricsReportCriteria(
            today.minusYears(DEFAULT_YEARS), today, DEFAULT_ORDER_BY, DEFAULT_ORDERING,
            List.of(), null, MetricsService.DEFAULT_REPORT_LIMIT);
    }

    /**
     * Validates the request parameters. An absent or blank value means "no filter" (or the default
     * number of documents).
     *
     * @throws HttpClientErrorException.BadRequest naming the first value that breaks a rule
     */
    public static MetricsReportCriteria parse(
        @Nullable String startDate, @Nullable String endDate, @Nullable String orderBy, @Nullable String ordering,
        @Nullable List<String> recordType, @Nullable String docId, @Nullable String noOfRecords
    ) {
        LocalDate from = parseDate(startDate, START_DATE_ERROR);
        LocalDate to = parseDate(endDate, END_DATE_ERROR);
        if (from != null && to != null && from.isAfter(to)) {
            throw badRequest(DATE_ORDER_ERROR);
        }
        return new MetricsReportCriteria(
            from,
            to,
            oneOf(orderBy, ORDER_BY_VALUES, ORDER_BY_ERROR),
            oneOf(ordering, ORDERING_VALUES, ORDERING_ERROR),
            recordTypes(recordType),
            parseDocId(docId),
            parseNoOfRecords(noOfRecords));
    }

    /** Start of the From day, or null for no lower bound. */
    public @Nullable Instant getStartInstant() {
        return startDate == null ? null : startDate.atStartOfDay().toInstant(ZoneOffset.UTC);
    }

    /**
     * The To date includes that day: the report keeps rows that end by this bound, so it is the
     * start of the next day, not of the To day itself. Null for no upper bound.
     */
    public @Nullable Instant getEndInstant() {
        return endDate == null ? null : endDate.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
    }

    /** The From date as the form's yyyy-MM-dd value, or "" for none. */
    public String getStartDateValue() {
        return startDate == null ? "" : startDate.toString();
    }

    /** The To date as the form's yyyy-MM-dd value, or "" for none. */
    public String getEndDateValue() {
        return endDate == null ? "" : endDate.toString();
    }

    /** The date inputs' min, yyyy-MM-dd. */
    public String getMinDateValue() {
        return MIN_DATE.toString();
    }

    /** The date inputs' max, yyyy-MM-dd. A 4-digit year here stops the browser taking a longer one. */
    public String getMaxDateValue() {
        return MAX_DATE.toString();
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.isBlank();
    }

    private static @Nullable LocalDate parseDate(@Nullable String date, String error) {
        if (isBlank(date)) {
            return null;
        }
        String value = date.strip();
        if (!DATE_PATTERN.matcher(value).matches()) {
            throw badRequest(error);
        }
        LocalDate parsed;
        try {
            parsed = LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw badRequest(error);
        }
        if (parsed.isBefore(MIN_DATE) || parsed.isAfter(MAX_DATE)) {
            throw badRequest(error);
        }
        return parsed;
    }

    private static @Nullable String oneOf(@Nullable String value, Set<String> allowed, String error) {
        if (isBlank(value)) {
            return null;
        }
        String v = value.strip();
        if (!allowed.contains(v)) {
            throw badRequest(error);
        }
        return v;
    }

    private static List<String> recordTypes(@Nullable List<String> recordType) {
        if (recordType == null) {
            return List.of();
        }
        List<String> types = recordType.stream().filter(t -> !isBlank(t)).map(String::strip).distinct().toList();
        if (!RECORD_TYPES.containsAll(types)) {
            throw badRequest(RECORD_TYPE_ERROR);
        }
        return types;
    }

    /** The document ID in canonical (lower-case) form, or null if none was given. */
    private static @Nullable String parseDocId(@Nullable String docId) {
        if (isBlank(docId)) {
            return null;
        }
        String id = docId.strip();
        if (!DOC_ID_PATTERN.matcher(id).matches()) {
            throw badRequest(DOC_ID_ERROR);
        }
        return id.toLowerCase(Locale.ROOT);
    }

    private static int parseNoOfRecords(@Nullable String noOfRecords) {
        if (isBlank(noOfRecords)) {
            return MetricsService.DEFAULT_REPORT_LIMIT;
        }
        String value = noOfRecords.strip();
        // Digits only, and at most 9 of them, so the parse cannot overflow
        if (!WHOLE_NUMBER.matcher(value).matches() || value.length() > 9) {
            throw badRequest(NO_OF_RECORDS_ERROR);
        }
        int n = Integer.parseInt(value);
        if (n < 1 || n > MetricsService.MAX_REPORT_LIMIT) {
            throw badRequest(NO_OF_RECORDS_ERROR);
        }
        return n;
    }

    private static HttpClientErrorException badRequest(String message) {
        return HttpClientErrorException.create(message, HttpStatus.BAD_REQUEST, message, null, null, null);
    }
}

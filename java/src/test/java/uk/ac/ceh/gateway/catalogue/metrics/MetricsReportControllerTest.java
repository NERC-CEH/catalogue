package uk.ac.ceh.gateway.catalogue.metrics;

import freemarker.template.Configuration;
import lombok.SneakyThrows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import uk.ac.ceh.gateway.catalogue.auth.oidc.WithMockCatalogueUser;
import uk.ac.ceh.gateway.catalogue.model.CatalogueUser;
import uk.ac.ceh.gateway.catalogue.catalogue.Catalogue;
import uk.ac.ceh.gateway.catalogue.catalogue.CatalogueService;
import uk.ac.ceh.gateway.catalogue.profiles.ProfileService;
import uk.ac.ceh.gateway.catalogue.AbstractMvcTest;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static uk.ac.ceh.gateway.catalogue.controllers.DocumentController.MAINTENANCE_ROLE;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WithMockCatalogueUser(grantedAuthorities = MAINTENANCE_ROLE)
@ActiveProfiles({"metrics", "test", "server-eidc", "search-basic"})
@DisplayName("MetricsController")

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class MetricsReportControllerTest extends AbstractMvcTest {

    @MockitoBean private MetricsService metricsService;
    @MockitoBean private ProfileService profileService;
    @MockitoBean private CatalogueService catalogueService;
    @Autowired private Configuration configuration;

    @BeforeEach
    @SneakyThrows
    void setup() {
        configuration.setSharedVariable("catalogues", catalogueService);
        configuration.setSharedVariable("profile", profileService);
    }

    private void givenDefaultCatalogue() {
        given(catalogueService.defaultCatalogue())
            .willReturn(Catalogue.builder()
                .id("eidc")
                .title("Foo")
                .url("https://example.com")
                .logo("eidc.png")
                .contactUrl("")
                .build());
    }

    @Test
    @SneakyThrows
    @DisplayName("Ensure model is rendered correctly")
    void showMetricsReportPage() {
        givenDefaultCatalogue();
        String testCatalogue = "testCatalogue";

        mvc.perform(get("/{catalogue}/metrics", testCatalogue).accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.TEXT_HTML_VALUE));
    }

    @Test
    @SneakyThrows
    @DisplayName("The page is sent without running the report, which it fetches as JSON once loaded")
    void pageDoesNotRunTheReport() {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue").accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk());

        verify(metricsService, never()).getMetricsReport(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @SneakyThrows
    @DisplayName("On first load the form shows the page's own defaults (metrics.ftlh), which the page then searches")
    void firstLoadFormShowsThePageDefaults() {
        givenDefaultCatalogue();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue").accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("value=\"" + today.minusYears(1) + "\"")))
            .andExpect(content().string(containsString("value=\"" + today + "\"")))
            .andExpect(content().string(containsString("value=\"downloads\" selected")))
            .andExpect(content().string(containsString("value=\"descending\" selected")))
            .andExpect(content().string(containsString("value=\"100\"")));
    }

    @Test
    @SneakyThrows
    @DisplayName("The To date includes that whole day")
    void endDateIncludesTheWholeDay() {
        // dri-one #461: the To date was midnight at its start, and the report keeps rows that end
        // by then, so a report "to 13 October" left out the 13th
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param("startDate", "2026-10-01")
                .param("endDate", "2026-10-13")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk());

        verify(metricsService).getMetricsReport(
            eq(Instant.parse("2026-10-01T00:00:00Z")),
            eq(Instant.parse("2026-10-14T00:00:00Z")),
            any(), any(), any(), any(), anyInt());
    }

    @Test
    @SneakyThrows
    @DisplayName("Test getMetricsReport with no parameters")
    void getMetricsReportNoParams() {
        givenDefaultCatalogue();

        String catalogueId = "testCatalogue";
        List<Map<String, String>> mockReport = new ArrayList<>();

        given(metricsService.getMetricsReport(null, null, null, null, null, null, MetricsService.DEFAULT_REPORT_LIMIT)).willReturn(mockReport);

        mvc.perform(get("/{catalogue}/metrics", catalogueId)
                .with(csrf())
                .accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.TEXT_HTML_VALUE));
    }

    @Test
    @SneakyThrows
    @DisplayName("Test getMetricsReport with parameters")
    void getMetricsReportWithParams() {
        givenDefaultCatalogue();

        String catalogueId = "testCatalogue";
        List<Map<String, String>> mockReport = new ArrayList<>();
        mockReport.add(new HashMap<>() {{
            put("document", "document");
            put("doc_title", "doc_title");
            put("record_type", "record_type");
            put("views", "1");
            put("downloads", "100");
        }});

        Instant startDate = Instant.now().minus(1, ChronoUnit.DAYS);
        Instant endDate = Instant.now();
        String orderBy = "views";
        String ordering = "descending";
        List<String> recordType = List.of("dataset");
        String docId = "abcd0001-0000-4000-8000-000000000001";
        Integer noOfRecords = 10;

        given(metricsService.getMetricsReport(startDate, endDate, orderBy, ordering, recordType, docId, noOfRecords)).willReturn(mockReport);

        mvc.perform(get("/{catalogue}/metrics", catalogueId)
                .param("startDate", "2024-01-01")
                .param("endDate", "2024-12-31")
                .param("orderBy", orderBy)
                .param("ordering", ordering)
                .param("recordType", "dataset")
                .param("docId", docId)
                .param("noOfRecords", String.valueOf(noOfRecords))
                .with(csrf())
                .accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.TEXT_HTML_VALUE));
    }


    @Test
    @SneakyThrows
    @DisplayName("Test getMetricsReport with missing parameters")
    void getMetricsReportWithMissingParams() {
        givenDefaultCatalogue();

        String catalogueId = "testCatalogue";
        List<Map<String, String>> mockReport = new ArrayList<>();

        given(metricsService.getMetricsReport(null, null, null, null, null, null, MetricsService.DEFAULT_REPORT_LIMIT)).willReturn(mockReport);

        mvc.perform(get("/{catalogue}/metrics", catalogueId)
                .with(csrf())
                .accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.TEXT_HTML_VALUE));
    }

    /** The principal {@code SecurityConfig}'s anonymous filter installs for a request with no Remote-User. */
    private static AnonymousAuthenticationToken anonymous() {
        return new AnonymousAuthenticationToken(
            "NotSure", CatalogueUser.PUBLIC_USER, AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
    }

    /** The regression guard — the report must not be reachable without logging in. */
    @Test
    @SneakyThrows
    @DisplayName("An anonymous request is forbidden and runs no query")
    void anonymousIsForbidden() {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .with(authentication(anonymous()))
                .accept(MediaType.TEXT_HTML))
            .andExpect(status().isForbidden());
        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .with(authentication(anonymous()))
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isForbidden());

        verify(metricsService, never()).getMetricsReport(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @SneakyThrows
    @WithMockCatalogueUser
    @DisplayName("A logged-in user without the maintenance role is forbidden and runs no query")
    void userWithoutRoleIsForbidden() {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue").accept(MediaType.TEXT_HTML))
            .andExpect(status().isForbidden());

        verify(metricsService, never()).getMetricsReport(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @SneakyThrows
    @DisplayName("The first load searches the last year, most downloaded first")
    void firstLoadUsesTheDefaults() {
        givenDefaultCatalogue();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue").accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk());

        verify(metricsService).getMetricsReport(
            eq(today.minusYears(1).atStartOfDay().toInstant(ZoneOffset.UTC)),
            eq(today.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)),
            eq("downloads"), eq("descending"), isNull(), isNull(),
            eq(MetricsService.DEFAULT_REPORT_LIMIT));
    }

    @Test
    @SneakyThrows
    @DisplayName("A search that leaves the dates empty has no date range")
    void emptiedDatesAreNotDefaulted() {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param("startDate", "")
                .param("endDate", "")
                .param("orderBy", "views")
                .param("ordering", "ascending")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk());

        verify(metricsService).getMetricsReport(isNull(), isNull(), eq("views"), eq("ascending"), isNull(), isNull(),
            eq(MetricsService.DEFAULT_REPORT_LIMIT));
    }

    @Test
    @SneakyThrows
    @DisplayName("noOfRecords defaults when empty")
    void noOfRecordsDefaults() {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param("noOfRecords", "")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk());

        verify(metricsService).getMetricsReport(isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
            eq(MetricsService.DEFAULT_REPORT_LIMIT));
    }

    @Test
    @SneakyThrows
    @DisplayName("noOfRecords may be the maximum")
    void noOfRecordsMayBeTheMaximum() {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param("noOfRecords", String.valueOf(MetricsService.MAX_REPORT_LIMIT))
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk());

        verify(metricsService).getMetricsReport(isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
            eq(MetricsService.MAX_REPORT_LIMIT));
    }

    static Stream<Arguments> invalidParameters() {
        String max = String.valueOf(MetricsService.MAX_REPORT_LIMIT + 1);
        return Stream.of(
            Arguments.of("startDate", "2026-13-01", MetricsReportCriteria.START_DATE_ERROR),
            Arguments.of("startDate", "2026-02-30", MetricsReportCriteria.START_DATE_ERROR),
            Arguments.of("startDate", "yesterday", MetricsReportCriteria.START_DATE_ERROR),
            Arguments.of("startDate", "202612-01-01", MetricsReportCriteria.START_DATE_ERROR),
            Arguments.of("startDate", "+20261-01-01", MetricsReportCriteria.START_DATE_ERROR),
            Arguments.of("startDate", "0999-12-31", MetricsReportCriteria.START_DATE_ERROR),
            Arguments.of("endDate", "01/12/2026", MetricsReportCriteria.END_DATE_ERROR),
            Arguments.of("endDate", "275760-09-13", MetricsReportCriteria.END_DATE_ERROR),
            Arguments.of("ordering", "desc", MetricsReportCriteria.ORDERING_ERROR),
            Arguments.of("noOfRecords", "0", MetricsReportCriteria.NO_OF_RECORDS_ERROR),
            Arguments.of("noOfRecords", "-5", MetricsReportCriteria.NO_OF_RECORDS_ERROR),
            Arguments.of("noOfRecords", "1.5", MetricsReportCriteria.NO_OF_RECORDS_ERROR),
            Arguments.of("noOfRecords", "abc", MetricsReportCriteria.NO_OF_RECORDS_ERROR),
            Arguments.of("noOfRecords", max, MetricsReportCriteria.NO_OF_RECORDS_ERROR),
            Arguments.of("noOfRecords", String.valueOf(Integer.MAX_VALUE), MetricsReportCriteria.NO_OF_RECORDS_ERROR),
            Arguments.of("noOfRecords", "99999999999999999999", MetricsReportCriteria.NO_OF_RECORDS_ERROR)
        );
    }

    @ParameterizedTest(name = "{0}={1}")
    @MethodSource("invalidParameters")
    @SneakyThrows
    @DisplayName("An invalid value is a 400 Bad Request with the form's message, and runs no query")
    void invalidParameterIsBadRequest(String name, String value, String message) {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param(name, value)
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString(message)));

        verify(metricsService, never()).getMetricsReport(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @SneakyThrows
    @DisplayName("A From date after the To date is a 400 Bad Request, and runs no query")
    void startDateAfterEndDateIsBadRequest() {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param("startDate", "2026-10-14")
                .param("endDate", "2026-10-13")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString(MetricsReportCriteria.DATE_ORDER_ERROR)));

        verify(metricsService, never()).getMetricsReport(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @SneakyThrows
    @DisplayName("The form shows the search it was produced for, with 4-digit-year date limits")
    void formShowsTheSearch() {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param("startDate", "2026-01-02")
                .param("endDate", "2026-03-04")
                .param("orderBy", "views")
                .param("ordering", "ascending")
                .param("recordType", "model")
                .param("noOfRecords", "25")
                .accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("value=\"2026-01-02\"")))
            .andExpect(content().string(containsString("value=\"2026-03-04\"")))
            .andExpect(content().string(containsString("min=\"1000-01-01\" max=\"9999-12-31\"")))
            .andExpect(content().string(containsString("value=\"views\" selected")))
            .andExpect(content().string(containsString("value=\"ascending\" selected")))
            .andExpect(content().string(containsString("value=\"model\" id=\"recordTypeModel\" name=\"recordType\" checked")))
            .andExpect(content().string(containsString("value=\"25\"")));
    }

    @Test
    @SneakyThrows
    @DisplayName("docId is passed on as a whole, canonical document ID")
    void docIdIsCanonicalised() {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param("docId", " ABCD0001-0000-4000-8000-000000000001 ")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk());

        verify(metricsService).getMetricsReport(isNull(), isNull(), isNull(), isNull(), isNull(),
            eq("abcd0001-0000-4000-8000-000000000001"), eq(MetricsService.DEFAULT_REPORT_LIMIT));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "abcd",                                     // partial
        "abcd0001000040008000000000000001",         // no hyphens
        "abcd0001-0000-4000-8000-00000000001",      // last group too short
        "abcd0001-0000-4000-8000-0000000000012",    // last group too long
        "abcd0001-0000-4000-8000-00000000000z",     // non-hex character
        "1-2-3-4-5"                                 // UUID.fromString would accept this
    })
    @SneakyThrows
    @DisplayName("A malformed docId is a 400 Bad Request and runs no query")
    void malformedDocIdIsBadRequest(String docId) {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param("docId", docId)
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString(MetricsReportCriteria.DOC_ID_ERROR)));
        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param("docId", docId)
                .accept(MediaType.TEXT_HTML))
            .andExpect(status().isBadRequest());

        verify(metricsService, never()).getMetricsReport(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @SneakyThrows
    @DisplayName("A blank docId means any document")
    void blankDocIdMeansAnyDocument() {
        givenDefaultCatalogue();

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param("docId", "   ")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk());

        verify(metricsService).getMetricsReport(isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
            eq(MetricsService.DEFAULT_REPORT_LIMIT));
    }

    /**
     * The app's mapper leaves out empty lists, so a report that found nothing was sent without
     * metricsReport, and the page kept showing the previous rows.
     */
    @Test
    @SneakyThrows
    @DisplayName("An empty report is sent as an empty list, not left out")
    void emptyReportIsSentAsAnEmptyList() {
        givenDefaultCatalogue();
        given(metricsService.getMetricsReport(any(), any(), any(), any(), any(), any(), any())).willReturn(List.of());

        mvc.perform(get("/{catalogue}/metrics", "testCatalogue")
                .param("docId", "abcd0001-0000-4000-8000-000000000001")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.metricsReport").isArray())
            .andExpect(jsonPath("$.metricsReport").isEmpty());
    }
}

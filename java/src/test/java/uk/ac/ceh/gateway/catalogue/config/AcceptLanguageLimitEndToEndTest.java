package uk.ac.ceh.gateway.catalogue.config;

import lombok.SneakyThrows;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import uk.ac.ceh.gateway.catalogue.indexing.jena.JenaIndexingService;
import uk.ac.ceh.gateway.catalogue.indexing.mapserver.MapServerIndexingService;
import uk.ac.ceh.gateway.catalogue.indexing.solr.SolrIndexingService;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;

/**
 * Tomcat refuses an Accept-Language header naming more than {@code maxLocaleCount} (10) languages
 * by throwing from {@code getLocale()}, which Spring's RequestContextFilter calls before any
 * controller. Seen in production as a 500 (2026-12-09). Only a real Tomcat enforces the limit,
 * so this runs over HTTP against the embedded server, not MockMvc.
 */
@ActiveProfiles({"test", "server-eidc", "search-basic"})
@DisplayName("Accept-Language limit, end to end")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AcceptLanguageLimitEndToEndTest {

    @LocalServerPort
    private int port;

    // Keep the context from indexing on start-up
    @MockitoBean @Qualifier("solr-index") SolrIndexingService indexService;
    @MockitoBean @Qualifier("jena-index") JenaIndexingService linkingService;
    @MockitoBean @Qualifier("mapserver-index") MapServerIndexingService mapserverService;

    private final HttpClient client = HttpClient.newHttpClient();

    private static String languages(int count) {
        return IntStream.range(0, count).mapToObj(i -> "x" + (char) ('a' + i)).collect(Collectors.joining(","));
    }

    @SneakyThrows
    private HttpResponse<String> getWithLanguages(int count) {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/robots.txt"))
            .header("Accept-Language", languages(count))
            .GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("Eleven languages is a 400, not a 500")
    void elevenLanguagesIsBadRequest() {
        var response = getWithLanguages(11);
        assertThat(response.statusCode(), equalTo(400));
        assertThat(response.body(), containsString("Accept-Language"));
    }

    @Test
    @DisplayName("Ten languages is served as usual")
    void tenLanguagesIsServed() {
        assertThat(getWithLanguages(10).statusCode(), equalTo(200));
    }
}

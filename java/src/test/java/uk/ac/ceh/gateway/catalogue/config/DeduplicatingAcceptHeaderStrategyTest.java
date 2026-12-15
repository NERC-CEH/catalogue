package uk.ac.ceh.gateway.catalogue.config;

import lombok.SneakyThrows;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.accept.ContentNegotiationStrategy;
import org.springframework.web.context.request.ServletWebRequest;

import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

@DisplayName("DeduplicatingAcceptHeaderStrategy")
class DeduplicatingAcceptHeaderStrategyTest {
    private final DeduplicatingAcceptHeaderStrategy strategy = new DeduplicatingAcceptHeaderStrategy();

    @SneakyThrows
    private List<MediaType> resolve(String accept) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/documents/x");
        if (accept != null) {
            request.addHeader(HttpHeaders.ACCEPT, accept);
        }
        return strategy.resolveMediaTypes(new ServletWebRequest(request));
    }

    @Test
    @DisplayName("A media range named twice is kept once, at its highest q-value")
    void duplicateRangeKeepsHighestQuality() {
        assertThat(resolve("*/*;q=0.8, */*;q=0.9"), contains(MediaType.parseMediaType("*/*;q=0.9")));
    }

    @Test
    @DisplayName("Distinct media ranges, and their order, are left alone")
    void distinctRangesAreUnchanged() {
        assertThat(
            resolve("text/html, application/json;q=0.9, */*;q=0.8"),
            contains(
                MediaType.TEXT_HTML,
                MediaType.parseMediaType("application/json;q=0.9"),
                MediaType.parseMediaType("*/*;q=0.8")
            )
        );
    }

    @Test
    @DisplayName("Media types that differ in a parameter other than q are not merged")
    void otherParametersKeepTypesApart() {
        assertThat(
            resolve("application/ld+json;profile=\"https://schema.org\", application/ld+json;q=0.5").size(),
            equalTo(2)
        );
    }

    @Test
    @DisplayName("No Accept header still means any media type")
    void noHeaderMeansAll() {
        assertThat(resolve(null), equalTo(ContentNegotiationStrategy.MEDIA_TYPE_ALL_LIST));
    }
}

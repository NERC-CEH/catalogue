package uk.ac.ceh.gateway.catalogue.config;

import jakarta.servlet.http.HttpServletRequestWrapper;
import lombok.SneakyThrows;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Locale;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;

@DisplayName("AcceptLanguageLimitFilter")
class AcceptLanguageLimitFilterTest {
    private final AcceptLanguageLimitFilter filter = new AcceptLanguageLimitFilter();

    @Test
    @SneakyThrows
    @DisplayName("Tomcat refusing the Accept-Language header is a 400, and the request goes no further")
    void tooManyLocalesIsBadRequest() {
        //given: Tomcat throws this from getLocale() past the connector's maxLocaleCount
        var request = new HttpServletRequestWrapper(new MockHttpServletRequest("GET", "/documents/x")) {
            @Override
            public Locale getLocale() {
                throw new IllegalArgumentException("More than the maximum allowed number of locales, [10], were detected.");
            }
        };
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        //when
        filter.doFilter(request, response, chain);

        //then
        assertThat(response.getStatus(), equalTo(400));
        assertThat(response.getContentAsString(), containsString("Accept-Language"));
        assertThat(chain.getRequest(), nullValue());
    }

    @Test
    @SneakyThrows
    @DisplayName("An ordinary request is passed on unchanged")
    void ordinaryRequestPassesThrough() {
        //given
        var request = new MockHttpServletRequest("GET", "/documents/x");
        request.addHeader("Accept-Language", "en-GB,en;q=0.9");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        //when
        filter.doFilter(request, response, chain);

        //then
        assertThat(response.getStatus(), equalTo(200));
        assertThat(chain.getRequest(), sameInstance(request));
    }
}

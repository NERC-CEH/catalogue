package uk.ac.ceh.gateway.catalogue.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;
import uk.ac.ceh.gateway.catalogue.controllers.ExceptionControllerHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Answers 400 when Tomcat refuses the Accept-Language header.
 *
 * <p>Tomcat throws {@link IllegalArgumentException} from {@code getLocale()} when the header names
 * more languages than the connector's {@code maxLocaleCount} (10), a limit that guards against
 * oversized headers. Spring's {@code RequestContextFilter} is the first to ask, before the
 * DispatcherServlet, so no {@code @ExceptionHandler} can see it and the client got a 500 with a
 * stack trace in the log. This filter asks first. The limit itself is kept.</p>
 *
 * <p>The 400 is written here rather than through {@code sendError}, whose error dispatch would
 * pass the same request through the filter chain again.</p>
 */
@Slf4j
public class AcceptLanguageLimitFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain chain
    ) throws ServletException, IOException {
        try {
            request.getLocale();
        } catch (IllegalArgumentException ex) {
            log.warn("400 BAD_REQUEST{}: Accept-Language refused: {}",
                ExceptionControllerHandler.describe(request), ex.getMessage());
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            response.setContentType(MediaType.TEXT_PLAIN_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("Bad Request: the Accept-Language header lists too many languages");
            return;
        }
        chain.doFilter(request, response);
    }
}

package uk.ac.ceh.gateway.catalogue.config;

import org.springframework.http.MediaType;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.accept.ContentNegotiationStrategy;
import org.springframework.web.accept.HeaderContentNegotiationStrategy;
import org.springframework.web.context.request.NativeWebRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the Accept header as {@link HeaderContentNegotiationStrategy} does, then keeps each media
 * range once, at the highest q-value it was given.
 *
 * <p>Spring pairs every acceptable range with every type the handler can produce and refuses to
 * sort more than 50 of the results. Ranges that differ only in q survive as separate pairs, so an
 * Accept header naming the all-types wildcard twice ({@code q=0.9} and {@code q=0.8}) doubled the
 * 28 types a record can be written as and turned a record read into a 500. Collapsing exact
 * duplicates leaves what the client asked for unchanged: it cannot accept a type twice.</p>
 */
public class DeduplicatingAcceptHeaderStrategy implements ContentNegotiationStrategy {
    private final HeaderContentNegotiationStrategy delegate = new HeaderContentNegotiationStrategy();

    @Override
    public List<MediaType> resolveMediaTypes(NativeWebRequest request) throws HttpMediaTypeNotAcceptableException {
        List<MediaType> requested = delegate.resolveMediaTypes(request);
        Map<MediaType, MediaType> byRange = new LinkedHashMap<>();
        for (MediaType mediaType : requested) {
            byRange.merge(
                mediaType.removeQualityValue(),
                mediaType,
                (kept, candidate) -> candidate.getQualityValue() > kept.getQualityValue() ? candidate : kept
            );
        }
        return byRange.size() == requested.size() ? requested : new ArrayList<>(byRange.values());
    }
}

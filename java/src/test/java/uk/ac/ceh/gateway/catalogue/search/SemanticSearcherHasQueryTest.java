package uk.ac.ceh.gateway.catalogue.search;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

/**
 * dri-one #570: missing, blank and the keyword default "*" are not queries a KNN search can
 * answer, so the search endpoints and the MCP tool skip the Bedrock call for them. Kept apart
 * from SemanticSearcherTest, whose strict-stubbing setup a static check never touches.
 */
@DisplayName("SemanticSearcher.hasQuery")
class SemanticSearcherHasQueryTest {

    @ParameterizedTest(name = "term={0}")
    @NullSource
    @ValueSource(strings = {"", "   ", "*", " * ", "\t*\n"})
    @DisplayName("There is no semantic query without a real term")
    void noQueryWithoutARealTerm(String term) {
        assertThat(SemanticSearcher.hasQuery(term), is(false));
    }

    @ParameterizedTest(name = "term={0}")
    @ValueSource(strings = {"river", "soil carbon in upland grasslands", "soil*", "**", "*river"})
    @DisplayName("A real term is a semantic query, even one containing *")
    void anyRealTermIsAQuery(String term) {
        assertThat(SemanticSearcher.hasQuery(term), is(true));
    }
}

package templates;

import freemarker.cache.FileTemplateLoader;
import freemarker.cache.MultiTemplateLoader;
import freemarker.cache.StringTemplateLoader;
import freemarker.cache.TemplateLoader;
import freemarker.template.Configuration;
import lombok.SneakyThrows;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.freemarker.FreeMarkerTemplateUtils;
import uk.ac.ceh.gateway.catalogue.model.Link;
import uk.ac.ceh.gateway.catalogue.model.MetadataDocument;
import uk.ac.ceh.gateway.catalogue.monitoring.MonitoringFacility;
import uk.ac.ceh.gateway.catalogue.monitoring.MonitoringNetwork;
import uk.ac.ceh.gateway.catalogue.quality.MetadataQualityService;
import uk.ac.ceh.gateway.catalogue.quality.Results;
import uk.ac.ceh.gateway.catalogue.templateHelpers.JenaLookupService;

import java.io.File;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Renders the relationships section of the monitoring facility and network pages
 * ({@code _facilityRelationships.ftlh}, {@code _networkRelationships.ftlh}).
 * <p>
 * A template that names a missing property throws {@code InvalidReferenceException} and 500s
 * every page of that type, which the model's own tests cannot see (dri-one #404).
 * <p>
 * The includes expect {@code monitoringBase.ftlh} imported as {@code m}, as the pages import it.
 * Importing it runs its top-level metadata quality check, hence the stub shared variable.
 */
@DisplayName("Monitoring facility and network relationships section")
class MonitoringRelationshipsTemplateTest {
    private static final String UTILISES = "https://digital.ceh.ac.uk/ontology/doo/utilises";

    private Configuration configuration;

    @SneakyThrows
    @BeforeEach
    void init() {
        val strings = new StringTemplateLoader();
        for (val include : List.of("_facilityRelationships.ftlh", "_networkRelationships.ftlh")) {
            strings.putTemplate("test-" + include, """
                <#import "html/monitoring/monitoringBase.ftlh" as m>
                <#include "html/monitoring/%s">
                """.formatted(include));
        }

        configuration = new Configuration(Configuration.VERSION_2_3_33);
        configuration.setTemplateLoader(new MultiTemplateLoader(new TemplateLoader[]{
            strings, new FileTemplateLoader(new File("../templates"))
        }));
        MetadataQualityService noProblems = id -> new Results(List.of(), id);
        configuration.setSharedVariable("metadataQuality", noProblems);
    }

    @SneakyThrows
    private String render(String include, MetadataDocument document) {
        return FreeMarkerTemplateUtils.processTemplateIntoString(
            configuration.getTemplate("test-" + include), document
        );
    }

    /** A Jena lookup in which a researchactivity, a dataset and a draft researchactivity all utilise {@code uri}. */
    private static JenaLookupService utilisedBy(String uri) {
        val jena = mock(JenaLookupService.class);
        when(jena.inverseRelationships(uri, UTILISES)).thenReturn(List.of(
            link("https://example.com/id/researchactivity", "COSMOS-UK", "researchActivity", "published"),
            link("https://example.com/id/dataset", "Soil moisture data", "dataset", "published"),
            link("https://example.com/id/draft", "Unreleased research activity", "researchActivity", "draft")
        ));
        return jena;
    }

    private static Link link(String href, String title, String type, String status) {
        return Link.builder().href(href).title(title).associationType(type).publicationStatus(status).build();
    }

    /** The text from {@code heading} up to the next key-value heading, or the end. */
    private static String section(String html, String heading) {
        int start = html.indexOf(">" + heading + "</div>");
        assertThat(start).as("heading %s", heading).isNotNegative();
        int end = html.indexOf("class=\"key\"", start);
        return end < 0 ? html.substring(start) : html.substring(start, end);
    }

    @Test
    @DisplayName("a facility lists the published research activities using it, and no datasets (dri-one #506)")
    void facility() {
        //given
        val facility = new MonitoringFacility();
        facility.setId("morley");
        facility.setUri("https://example.com/id/morley");
        facility.populateFromJenaService(utilisedBy(facility.getUri()));

        //when
        val actual = render("_facilityRelationships.ftlh", facility);

        //then
        assertThat(section(actual, "Used by")).contains("COSMOS-UK");
        assertThat(actual)
            .doesNotContain("Soil moisture data")
            .doesNotContain("Data produced")
            .doesNotContain("Unreleased research activity");
    }

    @Test
    @DisplayName("a network lists the published research activities using it, and no datasets (dri-one #506)")
    void network() {
        //given
        val network = new MonitoringNetwork();
        network.setId("cosmos-uk");
        network.setUri("https://example.com/id/cosmos-uk");
        network.populateFromJenaService(utilisedBy(network.getUri()));

        //when
        val actual = render("_networkRelationships.ftlh", network);

        //then
        assertThat(section(actual, "Used by")).contains("COSMOS-UK");
        assertThat(actual)
            .doesNotContain("Soil moisture data")
            .doesNotContain("Data produced")
            .doesNotContain("Unreleased research activity");
    }

    @Test
    @DisplayName("renders with no relationships at all")
    void empty() {
        //given
        val facility = new MonitoringFacility();
        facility.setId("empty");
        val network = new MonitoringNetwork();
        network.setId("empty");

        //when / then
        assertThat(render("_facilityRelationships.ftlh", facility)).doesNotContain("Used by");
        assertThat(render("_networkRelationships.ftlh", network)).doesNotContain("Used by");
    }
}

package uk.ac.ceh.gateway.catalogue.monitoring;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.val;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import uk.ac.ceh.gateway.catalogue.geometry.Geometry;
import tools.jackson.databind.json.JsonMapper;
import uk.ac.ceh.gateway.catalogue.model.Link;
import uk.ac.ceh.gateway.catalogue.templateHelpers.JenaLookupService;

import java.util.Collections;
import java.util.List;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.Mockito.when;

@DisplayName("MonitoringFacility")
class MonitoringFacilityTest {

    @Test
    @DisplayName("deserializes legacy pointsOfContact into contacts")
    void deserializesLegacyPointsOfContact() throws Exception {
        //given
        val json = """
            {"pointsOfContact": [{"displayName": "POC, 0."}]}
            """;

        //when
        val facility = new ObjectMapper().readValue(json, MonitoringFacility.class);

        //then
        assertThat(facility.getContacts().size(), equalTo(1));
    }

    @Test
    @DisplayName("has no geometry and boundingBox")
    void getEmptyWKTs() {
        //given
        val facility = new MonitoringFacility();
        val expected = Collections.emptyList();

        //when
        val actual = facility.getWKTs();

        //then
        assertThat(actual, equalTo(expected));
    }

    @Test
    @DisplayName("has geometry and no boundingBox")
    void getWKTs() {
        //given
        val facility = new MonitoringFacility();
        val geometry = Geometry
            .builder()
            .geometryString("{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"Point\",\"coordinates\":[-1.53,53.25]}}")
            .build();
        facility.setGeometry(geometry);

        //when
        val actual = facility.getWKTs();

        //then
        assertThat(actual.size(), equalTo(1));
    }

    @Test
    @DisplayName("populateFromJenaService")
    void populateFromJenaService() {
        //given
        val facility = new MonitoringFacility();
        String uri = "https://example.com/facility/test";
        facility.setUri(uri);

        val jenaService = org.mockito.Mockito.mock(JenaLookupService.class);

        when(jenaService.relationshipCombinedGeometriesWithOwner(
            uri,
            "https://digital.ceh.ac.uk/ontology/doo/hasChildFacility"))
            .thenReturn("combined-geometry-wkt");

        when(jenaService.relationships(uri, "http://purl.org/dc/terms/isPartOf"))
            .thenReturn(List.of(Link.builder().href("https://example.com/network/1").build()));

        when(jenaService.inverseRelationships(uri, "https://digital.ceh.ac.uk/ontology/doo/uses"))
            .thenReturn(List.of(Link.builder().href("https://example.com/activity/1").build()));

        when(jenaService.inverseRelationships(uri, "https://digital.ceh.ac.uk/ontology/doo/utilises"))
            .thenReturn(List.of(published("https://example.com/programme/1", "monitoringProgramme")));
        when(jenaService.relationships(uri, "http://purl.org/dc/terms/replaces"))
            .thenReturn(List.of(Link.builder().href("https://example.com/old-facility/1").build()));

        when(jenaService.inverseRelationships(uri, "http://purl.org/dc/terms/replaces"))
            .thenReturn(List.of(Link.builder().href("https://example.com/new-facility/1").build()));

        when(jenaService.relationships(uri, "https://digital.ceh.ac.uk/ontology/doo/hasChildFacility"))
            .thenReturn(List.of(Link.builder().href("https://example.com/child-facility/1").build()));

        when(jenaService.inverseRelationships(uri, "https://digital.ceh.ac.uk/ontology/doo/hasChildFacility"))
            .thenReturn(List.of(Link.builder().href("https://example.com/parent-facility/1").build()));

        when(jenaService.inverseRelationships(uri, "http://purl.org/dc/terms/relation"))
            .thenReturn(List.of(Link.builder().href("https://example.com/related/1").build()));

        when(jenaService.relationships(uri, "http://purl.org/dc/terms/relation"))
            .thenReturn(List.of(Link.builder().href("https://example.com/related/2").build()));

        //when
        facility.populateFromJenaService(jenaService);

        //then
        assertThat(facility.getRelCombinedGeometry(), equalTo("combined-geometry-wkt"));
        assertThat(facility.getRelBelongsToNetwork().size(), equalTo(1));
        assertThat(facility.getRelUsedBy().size(), equalTo(1));
        assertThat(facility.getRelUtilisedBy().size(), equalTo(1));
        assertThat(facility.getRelSupersedes().size(), equalTo(1));
        assertThat(facility.getRelSupersededBy().size(), equalTo(1));
        assertThat(facility.getRelChildFacility().size(), equalTo(1));
        assertThat(facility.getRelParentFacility().size(), equalTo(1));
        assertThat(facility.getRelRelated().size(), equalTo(2));
    }

    @Test
    @DisplayName("lists only published programmes as utilising it, in the page and the JSON")
    void keepsOnlyPublishedProgrammes() throws Exception {
        // dri-one #506: datasets could link with doo:utilises ("Produced at") for a while; such
        // a link left in the store is not a programme using the facility
        //given
        val facility = new MonitoringFacility();
        String uri = "https://example.com/facility/test";
        facility.setUri(uri);

        val jenaService = org.mockito.Mockito.mock(JenaLookupService.class);

        when(jenaService.inverseRelationships(uri, "https://digital.ceh.ac.uk/ontology/doo/utilises"))
            .thenReturn(List.of(
                published("https://example.com/researchActivity/1", "researchActivity"),
                published("https://example.com/dataset/1", "dataset"),
                Link.builder().href("https://example.com/programme/pending").associationType("monitoringProgramme")
                    .publicationStatus("pending").build()
            ));

        //when
        facility.populateFromJenaService(jenaService);

        //then
        assertThat(hrefs(facility.getRelUtilisedBy()), equalTo(List.of("https://example.com/programme/1")));
        val json = JsonMapper.builder().build().writeValueAsString(facility);
        assertThat(json.contains("https://example.com/dataset/1"), equalTo(false));
        assertThat(json.contains("https://example.com/programme/pending"), equalTo(false));
    }

    private static Link published(String href, String type) {
        return Link.builder()
            .href(href)
            .associationType(type)
            .publicationStatus("published")
            .build();
    }

    private static List<String> hrefs(List<Link> links) {
        return links.stream().map(Link::getHref).toList();
    }
}
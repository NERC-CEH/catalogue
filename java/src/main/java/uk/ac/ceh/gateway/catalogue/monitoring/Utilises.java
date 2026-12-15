package uk.ac.ceh.gateway.catalogue.monitoring;

import uk.ac.ceh.gateway.catalogue.model.Link;
import uk.ac.ceh.gateway.catalogue.relationships.RelationshipRules;

import java.util.List;

/**
 * {@code doo:utilises} links a research activity to a facility or network it runs at.
 * <p>
 * Datasets briefly offered it too, as "Produced at" (dri-one #404), but it is the wrong predicate
 * for that and was withdrawn (dri-one #506). A facility or network therefore lists only the
 * research activities among the records that utilise it, so a dataset link left in the store from that
 * time does not show up as "Used by".
 * <p>
 * Unpublished research activities are dropped too: Jena indexes drafts alongside published records, and
 * these links are served on public pages and in public JSON.
 */
public final class Utilises {
    public static final String PREDICATE = RelationshipRules.UTILISES;

    private static final String RESEARCH_ACTIVITY = "researchActivity";

    private Utilises() {}

    /** The published research activities that utilise a facility or network. */
    static List<Link> sources(List<Link> utilisedBy) {
        return utilisedBy.stream()
            .filter(link -> RESEARCH_ACTIVITY.equals(link.getAssociationType()))
            .filter(link -> "published".equalsIgnoreCase(link.getPublicationStatus()))
            .toList();
    }
}

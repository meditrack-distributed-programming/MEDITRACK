package ec.edu.uce.meditrack.referrals.adapters.readmodel;

import ec.edu.uce.meditrack.referrals.domain.ActorRole;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.HistoryAction;
import ec.edu.uce.meditrack.referrals.domain.HistoryEntry;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import ec.edu.uce.meditrack.referrals.query.ReadModelWriter;
import ec.edu.uce.meditrack.referrals.query.ReferralChange;
import ec.edu.uce.meditrack.referrals.query.ReferralDetailView;
import ec.edu.uce.meditrack.referrals.query.ReferralPage;
import ec.edu.uce.meditrack.referrals.query.ReferralReadStore;
import ec.edu.uce.meditrack.referrals.query.ReferralSearch;
import ec.edu.uce.meditrack.referrals.query.ReferralView;
import ec.edu.uce.meditrack.referrals.query.Viewer;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * The read model in OpenSearch: one document per referral, with its timeline inside.
 *
 * <p><b>Reading.</b> Every query starts from the filter of the viewer (their subject, facility or
 * patient id). The text of the person only goes into a {@code multi_match} query, which is plain
 * text and never a query language, so it can narrow the result but never widen it.
 *
 * <p><b>Writing.</b> One scripted update per event, run by OpenSearch on the document, so two
 * writers can never lose each other's change. The script adds the line of the timeline once for each
 * event id, and replaces the state only when the event is newer than the one already stored.
 * Applying the same event twice, or an old one after a new one, changes nothing.
 */
final class OpenSearchReferralReadStore implements ReferralReadStore, ReadModelWriter {

    /**
     * The order of the changes of a referral is the moment of the event: the version only counts the
     * submissions, so a received, an accepted and a closed referral all have the same version.
     */
    private static final String APPLY_CHANGE = """
            def c = params.c;
            if (ctx._source.history == null) { ctx._source.history = new ArrayList(); }
            boolean known = false;
            for (def h : ctx._source.history) { if (h.event_id == c.entry.event_id) { known = true; } }
            boolean newer = ctx._source.last_change_micros == null
                    || ctx._source.last_change_micros < c.state.last_change_micros;
            if (!known) { ctx._source.history.add(c.entry); }
            if (newer) { ctx._source.putAll(c.state); }
            if (known && !newer) { ctx.op = 'noop'; }
            """;

    private final OpenSearchHttp http;
    private final ReadModelIndexes indexes;

    OpenSearchReferralReadStore(OpenSearchHttp http, ReadModelIndexes indexes) {
        this.http = http;
        this.indexes = indexes;
    }

    // --- reading

    @Override
    public ReferralPage search(Viewer viewer, ReferralSearch search) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("track_total_hits", true);
        body.put("from", search.page() * search.size());
        body.put("size", search.size());
        body.put("sort", List.of(Map.of("last_change_micros", "desc"), Map.of("referral_id", "asc")));
        body.put("_source", Map.of("excludes", List.of("history")));
        body.put("query", query(viewer, search));

        JsonNode answer = http.call("POST", "/" + indexes.alias() + "/_search", body);
        List<ReferralView> items = new ArrayList<>();
        for (JsonNode hit : answer.get("hits").get("hits")) {
            items.add(view(hit.get("_source")));
        }
        return new ReferralPage(items, search.page(), search.size(),
                answer.get("hits").get("total").get("value").asLong());
    }

    @Override
    public Optional<ReferralDetailView> findById(Viewer viewer, UUID id) {
        Map<String, Object> body = Map.of(
                "size", 1,
                "query", Map.of("bool", Map.of("filter", List.of(
                        scope(viewer), Map.of("term", Map.of("referral_id", id.toString()))))));

        JsonNode hits = http.call("POST", "/" + indexes.alias() + "/_search", body).get("hits").get("hits");
        if (hits.isEmpty()) {
            return Optional.empty();
        }
        JsonNode source = hits.get(0).get("_source");
        List<HistoryEntry> history = new ArrayList<>();
        for (JsonNode entry : source.get("history")) {
            history.add(historyEntry(entry));
        }
        history.sort(Comparator.comparing(HistoryEntry::occurredAt));
        return Optional.of(new ReferralDetailView(view(source), history));
    }

    /** First the scope of the viewer, then what they asked for; the second can only narrow the first. */
    private static Map<String, Object> query(Viewer viewer, ReferralSearch search) {
        List<Object> filters = new ArrayList<>();
        filters.add(scope(viewer));
        if (search.status() != null) {
            filters.add(Map.of("term", Map.of("status", search.status().name())));
        }
        if (search.facilityId() != null) {
            String facility = search.facilityId().value();
            filters.add(Map.of("bool", Map.of("minimum_should_match", 1, "should", List.of(
                    Map.of("term", Map.of("origin_facility_id", facility)),
                    Map.of("term", Map.of("destination_facility_id", facility))))));
        }
        Map<String, Object> range = new LinkedHashMap<>();
        if (search.from() != null) {
            range.put("gte", micros(search.from()));
        }
        if (search.to() != null) {
            range.put("lt", micros(search.to()));
        }
        if (!range.isEmpty()) {
            filters.add(Map.of("range", Map.of("last_change_micros", range)));
        }

        Map<String, Object> bool = new LinkedHashMap<>();
        bool.put("filter", filters);
        if (search.text() != null) {
            bool.put("must", List.of(textQuery(viewer, search.text())));
        }
        return Map.of("bool", bool);
    }

    /** Plain text over the ids and the summary; a patient never searches the summary. */
    private static Map<String, Object> textQuery(Viewer viewer, String text) {
        List<String> fields = new ArrayList<>(List.of(
                "referral_id", "patient_id", "origin_facility_id", "destination_facility_id"));
        if (viewer.seesClinicalText()) {
            fields.add("summary");
        }
        Map<String, Object> match = new LinkedHashMap<>();
        match.put("query", text);
        match.put("fields", fields);
        match.put("operator", "and");
        match.put("lenient", true);
        return Map.of("multi_match", match);
    }

    private static Map<String, Object> scope(Viewer viewer) {
        String field = switch (viewer.role()) {
            case ORIGINATING_PHYSICIAN -> "physician_subject";
            case ORIGINATING_COORDINATOR -> "origin_facility_id";
            case RECEIVING_COORDINATOR -> "destination_facility_id";
            case PATIENT -> "patient_id";
        };
        return Map.of("term", Map.of(field, viewer.scopeValue()));
    }

    // --- writing

    @Override
    public void apply(ReferralChange change) {
        apply(indexes.alias(), change);
    }

    /** Applies a change to a given index: the projector builds a new one while the alias still serves the old. */
    void apply(String index, ReferralChange change) {
        Map<String, Object> script = new LinkedHashMap<>();
        script.put("lang", "painless");
        script.put("source", APPLY_CHANGE);
        script.put("params", Map.of("c", Map.of("state", state(change), "entry", entry(change))));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("scripted_upsert", true);
        body.put("script", script);
        body.put("upsert", Map.of());
        http.call("POST", "/" + index + "/_update/" + change.state().id() + "?retry_on_conflict=3", body);
    }

    private static Map<String, Object> state(ReferralChange change) {
        ReferralView r = change.state();
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("referral_id", r.id().toString());
        state.put("patient_id", r.patientId());
        state.put("origin_facility_id", r.originFacilityId());
        state.put("destination_facility_id", r.destinationFacilityId());
        state.put("referral_type", r.referralType().name());
        if (r.authorizationCode() != null) {
            state.put("authorization_code", r.authorizationCode());
        }
        state.put("summary", r.summary());
        state.put("status", r.status().name());
        state.put("version", r.version());
        state.put("physician_subject", r.physicianSubject());
        state.put("submitted_at", r.submittedAt().toString());
        state.put("updated_at", r.updatedAt().toString());
        state.put("receipt_deadline", r.receiptDeadline().toString());
        state.put("last_change_micros", micros(r.updatedAt()));
        return state;
    }

    private static Map<String, Object> entry(ReferralChange change) {
        HistoryEntry e = change.entry();
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("event_id", change.eventId().toString());
        entry.put("action", e.action().name());
        if (e.fromStatus() != null) {
            entry.put("from_status", e.fromStatus().name());
        }
        entry.put("to_status", e.toStatus().name());
        entry.put("version", e.version());
        entry.put("actor_subject", e.actorSubject());
        entry.put("actor_role", e.actorRole().name());
        entry.put("facility_id", e.facilityId().value());
        if (e.reason() != null) {
            entry.put("reason", e.reason());
        }
        entry.put("occurred_at", e.occurredAt().toString());
        return entry;
    }

    // --- from the document to the views

    private static ReferralView view(JsonNode source) {
        return new ReferralView(
                UUID.fromString(text(source, "referral_id")),
                text(source, "patient_id"),
                text(source, "origin_facility_id"),
                text(source, "destination_facility_id"),
                ReferralType.valueOf(text(source, "referral_type")),
                source.hasNonNull("authorization_code") ? text(source, "authorization_code") : null,
                source.hasNonNull("summary") ? text(source, "summary") : null,
                ReferralStatus.valueOf(text(source, "status")),
                source.get("version").asInt(),
                text(source, "physician_subject"),
                Instant.parse(text(source, "submitted_at")),
                Instant.parse(text(source, "updated_at")),
                Instant.parse(text(source, "receipt_deadline")));
    }

    private static HistoryEntry historyEntry(JsonNode entry) {
        return new HistoryEntry(
                HistoryAction.valueOf(text(entry, "action")),
                entry.hasNonNull("from_status") ? ReferralStatus.valueOf(text(entry, "from_status")) : null,
                ReferralStatus.valueOf(text(entry, "to_status")),
                entry.get("version").asInt(),
                text(entry, "actor_subject"),
                ActorRole.valueOf(text(entry, "actor_role")),
                new FacilityId(text(entry, "facility_id")),
                entry.hasNonNull("reason") ? text(entry, "reason") : null,
                Instant.parse(text(entry, "occurred_at")));
    }

    private static String text(JsonNode node, String field) {
        return node.get(field).asString();
    }

    /** Microseconds since 1970: what the database of the events keeps, so the order is exact. */
    private static long micros(Instant instant) {
        return ChronoUnit.MICROS.between(Instant.EPOCH, instant);
    }
}

package com.tripscout.publication;

import static com.tripscout.shared.Texts.normalise;
import static com.tripscout.shared.Texts.slug;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tripscout.normalisation.Normalised;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Publication decision (blueprint §6.4, first-slice rows) and the single transaction that applies it. */
@Service
public class Publisher {
    public enum Decision { AUTO_PUBLISH, AUTO_PUBLISH_PARTIAL, PROBATION, HOLD, SOURCE_OFF, REVISION_APPLIED, REVISION_HELD, NO_MATERIAL_CHANGE }

    public record Outcome(Decision decision, List<String> reasons, String slug) {}

    public record Input(UUID sourceId, UUID operatorId, UUID documentId, UUID versionId, Normalised data,
                        String rawJson, String modelId, String promptVersion, String schemaVersion) {}

    private final JdbcClient db;
    private final ObjectMapper json;
    private final Clock clock;
    private final double critical;
    private final RevisionApplier revisions;

    Publisher(JdbcClient db, ObjectMapper json, Clock clock, @Value("${tripscout.rules.critical-threshold}") double critical,
              @Value("${tripscout.rules.price-change-auto-pct:20}") int priceChangePct,
              @Value("${tripscout.rules.bulk-removal-pct:50}") int bulkRemovalPct) {
        this.revisions = new RevisionApplier(this, db, clock, priceChangePct, bulkRemovalPct);
        this.db = db;
        this.json = json;
        this.clock = clock;
        this.critical = critical;
    }

    @Transactional
    public Outcome apply(Input in) {
        Normalised n = in.data();
        var reasons = new ArrayList<String>();
        LocalDate today = LocalDate.now(clock);
        var departures = n.departures().stream().filter(d -> d.evidence().confidence() >= critical)
                .map(Normalised.Departure::date).distinct().sorted().toList();
        // Two different verified amounts for one fare basis contradict each other: publish neither.
        var fares = new ArrayList<Normalised.Fare>();
        for (var f : n.fares()) {
            boolean accepted = f.evidence().confidence() >= critical;
            boolean conflict = n.fares().stream().anyMatch(o -> o.key().equals(f.key()) && o.amountMinor() != f.amountMinor());
            if (accepted && !conflict && fares.stream().noneMatch(o -> o.key().equals(f.key()))) fares.add(f);
            else if (!accepted || conflict) reasons.add((conflict ? "FARE_CONTRADICTION " : "FARE_WITHHELD ") + f.key());
        }
        long withheldDates = n.evidence().stream()
                .filter(e -> e.fieldPath().startsWith("departures[") && e.confidence() < critical).count();
        if (withheldDates > 0) reasons.add("DEPARTURES_WITHHELD " + withheldDates);

        UUID placeId = n.packageName() == null ? null : primaryPlace(destinationWords(n.packageName()));
        var missing = new ArrayList<String>();
        if (n.operatorName() == null) missing.add("operator");
        if (n.packageName() == null) missing.add("name");
        if (placeId == null) missing.add("destination");
        if (n.durationDays() == null) missing.add("duration");
        // A source that prints no date at all may be listed as "dates on request"; passed dates are not that.
        if (!n.datesOnRequest() && departures.stream().noneMatch(d -> !d.isBefore(today))) missing.add("upcoming departure");

        if (!n.itinerary().isEmpty() && !n.itineraryComplete()) reasons.add("ITINERARY_PARTIAL kept " + n.itinerary().size() + " days");
        if (n.itinerary().isEmpty()) reasons.add("ITINERARY_UNAVAILABLE");

        UUID draftId = UUID.randomUUID();
        var current = db.sql("SELECT id, slug, publication_status FROM tour_package WHERE source_document_id = ? FOR UPDATE")
                .param(in.documentId()).query().listOfRows();
        if (!current.isEmpty()) {
            return revisions.apply(in, current.getFirst(), draftId, departures, fares, missing, placeId, reasons);
        }
        Decision decision;
        String trust = db.sql("SELECT trust_mode FROM source WHERE id = ? FOR UPDATE").param(in.sourceId()).query(String.class).single();
        if (!missing.isEmpty()) {
            decision = Decision.HOLD;
            reasons.add("MISSING " + String.join(", ", missing));
        } else if (trust.equals("OFF") || trust.equals("TAKEDOWN")) {
            decision = Decision.SOURCE_OFF;
        } else if (trust.equals("PROBATION")) {
            decision = Decision.PROBATION;
        } else {
            decision = fares.isEmpty() || reasons.stream().anyMatch(r -> !r.equals("ITINERARY_UNAVAILABLE")) ? Decision.AUTO_PUBLISH_PARTIAL : Decision.AUTO_PUBLISH;
        }
        if (fares.isEmpty()) reasons.add("NO_PUBLISHABLE_FARE");

        var evidenceIds = record(in, draftId, decision, reasons);

        if (decision == Decision.HOLD || decision == Decision.SOURCE_OFF) {
            if (decision == Decision.HOLD) review("CRITICAL_MISSING", "S1", null, draftId, "hold:" + in.versionId(), String.join("; ", reasons));
            return new Outcome(decision, reasons, null);
        }

        String packageSlug = slug(n.operatorName() + " " + n.packageName());
        if (db.sql("SELECT type = 'WEBSITE' FROM source WHERE id = ?").param(in.sourceId()).query(Boolean.class).single()) {
            String base = packageSlug;
            for (int i = 2; db.sql("SELECT count(*) FROM tour_package WHERE slug = ?").param(packageSlug).query(Long.class).single() > 0; i++) {
                packageSlug = base + "-" + i;
            }
        }
        boolean exists = db.sql("SELECT count(*) FROM tour_package WHERE slug = ? OR source_document_id = ?")
                .params(packageSlug, in.documentId()).query(Long.class).single() > 0;
        if (exists) {
            // Revision and duplicate handling is not built yet: never overwrite published data.
            review("REVISION_PENDING", "S2", null, draftId, "revision:" + packageSlug + ":" + in.versionId(), packageSlug);
            reasons.add("PACKAGE_EXISTS (revision handling not implemented)");
            return new Outcome(Decision.HOLD, reasons, packageSlug);
        }

        UUID packageId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        String itineraryStatus = n.itinerary().isEmpty() ? "UNAVAILABLE" : n.itineraryComplete() ? "COMPLETE" : "PARTIAL";
        db.sql("INSERT INTO tour_package (id, operator_id, slug, name, duration_days, duration_note, publication_status, verification_status, "
                        + "itinerary_status, itinerary, inclusions, exclusions, source_document_id) "
                        + "VALUES (?,?,?,?,?,?,'DRAFT','UNVERIFIED',?,?::jsonb,?::jsonb,?::jsonb,?)")
                .params(packageId, in.operatorId(), packageSlug, n.packageName(), n.durationDays(), n.durationNote(), itineraryStatus,
                        write(Map.of("v", 1, "data", n.itinerary())), write(Map.of("v", 1, "data", n.inclusions())),
                        write(Map.of("v", 1, "data", n.exclusions())), in.documentId()).update();
        db.sql("UPDATE tour_package SET schedule = ? WHERE id = ?").params(n.datesOnRequest() ? "ON_REQUEST" : "FIXED", packageId).update();
        db.sql("INSERT INTO package_place VALUES (?, ?, 'PRIMARY_DESTINATION')").params(packageId, placeId).update();
        db.sql("INSERT INTO package_place SELECT DISTINCT ?::uuid, place_id, 'COVERED_DESTINATION' FROM place_alias "
                        + "WHERE position(normalized_alias IN ?) > 0 AND place_id <> ?")
                .params(packageId, normalise(destinationWords(n.packageName())), placeId).update();
        // A tour in a place is also a tour in the region that contains it (East Sikkim -> Sikkim).
        db.sql("INSERT INTO package_place SELECT DISTINCT pp.package_id, c.parent_id, 'COVERED_DESTINATION' FROM package_place pp "
                        + "JOIN place c ON c.id = pp.place_id WHERE pp.package_id = ? AND c.parent_id IS NOT NULL ON CONFLICT DO NOTHING")
                .param(packageId).update();
        db.sql("INSERT INTO package_variant VALUES (?, ?, 'DEFAULT')").params(variantId, packageId).update();
        for (var date : departures) {
            db.sql("INSERT INTO tour_departure (id, variant_id, departure_date, last_verified_at) VALUES (?,?,?, now())")
                    .params(UUID.randomUUID(), variantId, date).update();
        }
        for (var f : fares) {
            insertFare(variantId, f);
        }
        for (var c : n.contacts()) {
            db.sql("INSERT INTO operator_contact (id, operator_id, type, value) VALUES (?,?,?,?) ON CONFLICT DO NOTHING")
                    .params(UUID.randomUUID(), in.operatorId(), c.type(), c.value()).update();
        }
        db.sql("UPDATE operator SET contact_status = ?, updated_at = now() WHERE id = ?")
                .params(n.contacts().isEmpty() ? "NO_VERIFIED_CHANNEL" : "HAS_VERIFIED_CHANNEL", in.operatorId()).update();

        // Earlier "held" notices for this document are answered now that it has a package.
        db.sql("UPDATE review_item SET status = 'SUPERSEDED', updated_at = now() WHERE kind = 'CRITICAL_MISSING' AND status = 'OPEN' "
                + "AND draft_id IN (SELECT x.id FROM extracted_draft x JOIN source_document_version v ON v.id = x.document_version_id "
                + "WHERE v.document_id = ?)").param(in.documentId()).update();
        UUID revisionId = UUID.randomUUID();
        db.sql("INSERT INTO package_revision (id, package_id, revision_no, draft_id, snapshot, cause, actor) VALUES (?,?,1,?,?::jsonb,'AUTO_PUBLISH','system')")
                .params(revisionId, packageId, draftId, write(Map.of("name", n.packageName(), "durationDays", n.durationDays(),
                        "departures", departures.stream().map(LocalDate::toString).toList(),
                        "fares", fares.stream().map(f -> Map.of("key", f.key(), "amountMinor", f.amountMinor())).toList()))).update();
        link(revisionId, evidenceIds);

        for (String reason : reasons) {
            if (reason.startsWith("FARE_") || reason.startsWith("DEPARTURES_")) {
                review("UNIT_WITHHELD", "S2", packageId, draftId, "withheld:" + packageId + ":" + reason, reason);
            }
        }
        if (itineraryStatus.equals("PARTIAL")) {
            review("ITINERARY_PARTIAL", "S3", packageId, draftId, "itinerary:" + packageId, packageSlug);
        }
        if (decision == Decision.PROBATION) {
            review("PROBATION", "S2", packageId, draftId, "probation:" + packageId, packageSlug);
        } else {
            makePublic(packageId, "system");
        }
        return new Outcome(decision, reasons, packageSlug);
    }

    void insertFare(UUID variantId, Normalised.Fare f) {
        UUID departureId = null;
        if (f.departureDate() != null) {
            departureId = db.sql("SELECT id FROM tour_departure WHERE variant_id = ? AND departure_date = ?")
                    .params(variantId, java.sql.Date.valueOf(f.departureDate())).query(UUID.class).optional().orElse(null);
            if (departureId == null) return; // its date was not accepted, so neither is its price
        }
        UUID fareId = UUID.randomUUID();
        db.sql("INSERT INTO fare_option (id, variant_id, passenger_type, age_min, age_max, occupancy, seat_basis, pricing_basis, amount_minor, "
                        + "currency, tax_status, transport_fare_status, comparable, source_text) VALUES (?,?,?,?,?,?,?,'PER_PERSON',?,'INR',?,?,?,?)")
                .params(fareId, variantId, f.passengerType(), f.ageMin(), f.ageMax(), f.occupancy(), f.seatBasis(),
                        f.amountMinor(), f.taxStatus(), f.transportStatus(), f.comparable(), f.evidence().quote()).update();
        db.sql("UPDATE fare_option SET departure_id = ?, transport_note = ? WHERE id = ?").params(departureId, f.transportNote(), fareId).update();
    }

    List<UUID> record(Input in, UUID draftId, Decision decision, List<String> reasons) {
        db.sql("INSERT INTO extracted_draft (id, document_version_id, raw_output, model_id, prompt_version, schema_version, decision, decision_reasons) "
                        + "VALUES (?, ?, ?::jsonb, ?, ?, ?, ?, ?::jsonb)")
                .params(draftId, in.versionId(), in.rawJson(), in.modelId(), in.promptVersion(), in.schemaVersion(),
                        decision.name(), write(reasons)).update();
        var accepted = new ArrayList<UUID>();
        for (var e : in.data().evidence()) {
            UUID id = UUID.randomUUID();
            boolean ok = e.confidence() >= critical;
            db.sql("INSERT INTO field_evidence (id, draft_id, document_version_id, field_path, field_class, normalized_value, normalisation_note, "
                            + "page, quote, quote_verified, binding_verified, computed_confidence, status) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)")
                    .params(id, draftId, in.versionId(), e.fieldPath(), e.fieldClass().name(), e.value(), e.note(), e.page(), e.quote(),
                            e.quoteVerified(), e.bindingVerified(), e.confidence(), ok ? "ACCEPTED" : "WITHHELD").update();
            if (ok) accepted.add(id);
        }
        return accepted;
    }

    void link(UUID revisionId, List<UUID> evidenceIds) {
        evidenceIds.forEach(e -> db.sql("INSERT INTO revision_evidence VALUES (?, ?)").params(revisionId, e).update());
    }

    /**
     * A website listing is gone. Dates now offered by another listing of the same page are withdrawn here;
     * the others are kept and marked as no longer confirmed. Nothing is deleted.
     */
    @Transactional
    public boolean listingVanished(UUID documentId, List<LocalDate> datesElsewhere) {
        var row = db.sql("SELECT p.id, p.publication_status FROM tour_package p WHERE p.source_document_id = ?")
                .param(documentId).query().listOfRows();
        if (row.isEmpty()) return false;
        UUID packageId = (UUID) row.getFirst().get("id");
        var departures = db.sql("SELECT d.id, d.departure_date, d.source_presence FROM tour_departure d JOIN package_variant v "
                        + "ON v.id = d.variant_id WHERE v.package_id = ? AND d.departure_date >= ? AND d.source_presence = 'CONFIRMED_IN_LATEST'")
                .params(packageId, java.sql.Date.valueOf(LocalDate.now(clock))).query().listOfRows();
        if (departures.isEmpty()) return false;
        for (var d : departures) {
            LocalDate date = ((java.sql.Date) d.get("departure_date")).toLocalDate();
            db.sql("UPDATE tour_departure SET source_presence = ? WHERE id = ?")
                    .params(datesElsewhere.contains(date) ? "WITHDRAWN_BY_SOURCE" : "NOT_IN_LATEST_RETAINED", d.get("id")).update();
        }
        review("LISTING_GONE", "S2", packageId, null, "gone:" + packageId, "The listing is no longer on the operator's site");
        if ("PUBLISHED".equals(row.getFirst().get("publication_status"))) makePublic(packageId, "system");
        return true;
    }

    /** Human approval of a package from a source on probation. */
    @Transactional
    public List<String> approve(String packageSlug, String actor) {
        var row = db.sql("SELECT p.id AS pid, d.source_id AS sid FROM tour_package p JOIN source_document d ON d.id = p.source_document_id "
                        + "WHERE p.slug = ? AND p.publication_status = 'DRAFT'").param(packageSlug).query().singleRow();
        UUID packageId = (UUID) row.get("pid");
        UUID sourceId = (UUID) row.get("sid");
        var published = new ArrayList<String>();
        db.sql("SELECT trust_mode FROM source WHERE id = ? FOR UPDATE").param(sourceId).query(String.class).single();
        makePublic(packageId, actor);
        published.add(packageSlug);
        int remaining = db.sql("UPDATE source SET probation_remaining = greatest(probation_remaining - 1, 0), updated_at = now() "
                        + "WHERE id = ? RETURNING probation_remaining").param(sourceId).query(Integer.class).single();
        if (remaining == 0) {
            // Probation passed: the source becomes ON and its waiting packages go out without further review.
            db.sql("UPDATE source SET trust_mode = 'ON' WHERE id = ? AND trust_mode = 'PROBATION'").param(sourceId).update();
            var waiting = db.sql("SELECT p.id, p.slug FROM tour_package p JOIN source_document d ON d.id = p.source_document_id "
                            + "WHERE d.source_id = ? AND p.publication_status = 'DRAFT'").param(sourceId).query().listOfRows();
            for (var w : waiting) {
                makePublic((UUID) w.get("id"), "system");
                published.add((String) w.get("slug"));
            }
        }
        return published;
    }

    /**
     * Takes an operator off the site without deleting anything: its tours are unpublished and its sources switched
     * off, so the nightly check neither reads them again nor publishes anything new from them.
     */
    @Transactional
    public int unlistOperator(String operatorSlug, String reason, String actor) {
        UUID operator = db.sql("SELECT id FROM operator WHERE slug = ?").param(operatorSlug).query(UUID.class).single();
        db.sql("UPDATE source SET trust_mode = 'OFF', updated_at = now() WHERE operator_id = ?").param(operator).update();
        db.sql("DELETE FROM search_offer WHERE package_id IN (SELECT id FROM tour_package WHERE operator_id = ?)").param(operator).update();
        db.sql("UPDATE review_item SET status = 'DISMISSED', updated_at = now() WHERE status = 'OPEN' "
                + "AND package_id IN (SELECT id FROM tour_package WHERE operator_id = ?)").param(operator).update();
        int unpublished = db.sql("UPDATE tour_package SET publication_status = 'UNPUBLISHED', updated_at = now() "
                + "WHERE operator_id = ? AND publication_status IN ('PUBLISHED', 'DRAFT')").param(operator).update();
        db.sql("INSERT INTO audit_log (id, actor, action, entity_type, entity_id, detail) "
                        + "VALUES (?, ?, 'UNLIST_OPERATOR', 'operator', ?, jsonb_build_object('reason', ?::text, 'tours', ?::int))")
                .params(UUID.randomUUID(), actor, operator, reason, unpublished).update();
        return unpublished;
    }

    void makePublic(UUID packageId, String actor) {
        db.sql("UPDATE tour_package SET publication_status = 'PUBLISHED', updated_at = now() WHERE id = ?").param(packageId).update();
        db.sql("UPDATE review_item SET status = 'RESOLVED', updated_at = now() WHERE package_id = ? AND kind = 'PROBATION' AND status = 'OPEN'")
                .param(packageId).update();
        db.sql("DELETE FROM search_offer WHERE package_id = ?").param(packageId).update();
        db.sql("""
                INSERT INTO search_offer (package_id, departure_id, departure_date, fare_id, amount_minor, currency, comparable, basis_code)
                SELECT v.package_id, d.id, d.departure_date, f.id, f.amount_minor, f.currency, coalesce(f.comparable, false),
                       CASE WHEN f.comparable THEN 'ADULT_DOUBLE_PP|TAX_' || f.tax_status || '|TRANSPORT_' || f.transport_fare_status END
                FROM package_variant v
                JOIN tour_departure d ON d.variant_id = v.id AND d.departure_status NOT IN ('CANCELLED','SOLD_OUT') AND d.source_presence <> 'WITHDRAWN_BY_SOURCE'
                LEFT JOIN fare_option f ON f.variant_id = v.id AND f.publication_state = 'PUBLISHED'
                    AND (f.departure_id IS NULL OR f.departure_id = d.id)
                WHERE v.package_id = ?""").param(packageId).update();
        db.sql("INSERT INTO audit_log (id, actor, action, entity_type, entity_id) VALUES (?, ?, 'PUBLISH', 'tour_package', ?)")
                .params(UUID.randomUUID(), actor, packageId).update();
    }

    void review(String kind, String severity, UUID packageId, UUID draftId, String fingerprint, String detail) {
        db.sql("INSERT INTO review_item (id, kind, severity, package_id, draft_id, fingerprint, detail) VALUES (?,?,?,?,?,?,?) "
                        + "ON CONFLICT (fingerprint) WHERE status = 'OPEN' DO UPDATE SET detail = excluded.detail, draft_id = excluded.draft_id, updated_at = now()")
                .params(UUID.randomUUID(), kind, severity, packageId, draftId, fingerprint, detail).update();
    }

    /** The name without where the tour starts or ends: "(from Delhi)", "(Jammu to Jammu)", "Ex Hyderabad" are not destinations. */
    static String destinationWords(String name) {
        String words = name.replaceAll("\\((?:from [^)]*|[^)]* to [^)]*)\\)", " ").replaceAll("(?i)\\bex[ .-]+\\w+", " ").strip();
        return words.isEmpty() ? name : words;
    }

    /** Earliest place alias in the package name; longest wins on a tie. Unmatched means no destination. */
    private UUID primaryPlace(String packageName) {
        return db.sql("SELECT place_id FROM place_alias WHERE position(normalized_alias IN ?) > 0 "
                        + "ORDER BY position(normalized_alias IN ?), length(normalized_alias) DESC LIMIT 1")
                .params(normalise(packageName), normalise(packageName)).query(UUID.class).optional().orElse(null);
    }

    String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}

package com.tripscout.publication;

import static com.tripscout.shared.Texts.squash;

import com.tripscout.normalisation.Normalised;
import com.tripscout.publication.Publisher.Decision;
import com.tripscout.publication.Publisher.Input;
import com.tripscout.publication.Publisher.Outcome;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Applies a new version of a document that already has a package (blueprint §6.4 rows 12-15, §7).
 * Runs inside the Publisher's transaction. Nothing published is ever deleted.
 */
class RevisionApplier {
    private record Change(String op, String path, String before, String after, String outcome) {}

    private final Publisher publisher;
    private final JdbcClient db;
    private final Clock clock;
    private final int priceChangePct;
    private final int bulkRemovalPct;

    RevisionApplier(Publisher publisher, JdbcClient db, Clock clock, int priceChangePct, int bulkRemovalPct) {
        this.publisher = publisher;
        this.db = db;
        this.clock = clock;
        this.priceChangePct = priceChangePct;
        this.bulkRemovalPct = bulkRemovalPct;
    }

    Outcome apply(Input in, Map<String, Object> current, UUID draftId, List<LocalDate> newDates, List<Normalised.Fare> newFares,
                  List<String> missing, UUID placeId, List<String> reasons) {
        Normalised n = in.data();
        UUID packageId = (UUID) current.get("id");
        String slug = (String) current.get("slug");
        UUID variantId = db.sql("SELECT id FROM package_variant WHERE package_id = ? AND variant_key = 'DEFAULT'")
                .param(packageId).query(UUID.class).single();
        LocalDate today = LocalDate.now(clock);
        // Same Drive file id = same document lineage = full replacement. A manual re-upload proves no such thing.
        String sourceType = db.sql("SELECT type FROM source WHERE id = ?").param(in.sourceId()).query(String.class).single();
        String coverage = (sourceType.startsWith("GOOGLE_DRIVE") || sourceType.equals("WEBSITE")) && !newDates.isEmpty() ? "FULL_REPLACEMENT" : "UNKNOWN";
        String newText = squash(n.evidence().stream().map(Normalised.Evidence::quote).filter(q -> q != null).reduce("", (a, b) -> a + " " + b));

        var oldDates = db.sql("SELECT departure_date, source_presence FROM tour_departure WHERE variant_id = ? AND departure_date >= ?")
                .params(variantId, Date.valueOf(today))
                .query((rs, i) -> Map.entry(rs.getDate(1).toLocalDate(), rs.getString(2))).list();
        var liveOld = oldDates.stream().filter(e -> !e.getValue().equals("WITHDRAWN_BY_SOURCE")).map(Map.Entry::getKey).toList();
        var removed = liveOld.stream().filter(d -> !newDates.contains(d)).toList();

        String hold = null;
        UUID currentPlace = db.sql("SELECT place_id FROM package_place WHERE package_id = ? AND role = 'PRIMARY_DESTINATION'")
                .param(packageId).query(UUID.class).single();
        if (!missing.isEmpty()) hold = "MISSING " + String.join(", ", missing);
        else if (!currentPlace.equals(placeId)) hold = "DESTINATION_CHANGED";
        else if (!liveOld.isEmpty() && removed.size() * 100 > liveOld.size() * bulkRemovalPct) {
            // Most dates vanishing at once looks like a broken extraction, not an operator decision.
            hold = "BULK_REMOVAL " + removed.size() + " of " + liveOld.size() + " upcoming departures";
        }
        if (hold != null) {
            reasons.add(hold);
            publisher.record(in, draftId, Decision.REVISION_HELD, reasons);
            publisher.review("REVISION_HELD", "S1", packageId, draftId, "revision-held:" + packageId + ":" + in.versionId(), hold);
            return new Outcome(Decision.REVISION_HELD, reasons, slug);
        }

        var changes = new ArrayList<Change>();
        var reviews = new ArrayList<String[]>(); // kind, severity, key, detail
        applyDepartures(variantId, today, newDates, oldDates, removed, coverage, in, changes, reviews);
        applyFares(variantId, newFares, n, newText, changes, reviews);
        applyContent(packageId, n, changes, reviews);
        // A tour still waiting for approval has never been public, so a corrected reading of its name replaces the old one.
        db.sql("UPDATE tour_package SET name = ? WHERE id = ? AND publication_status = 'DRAFT' AND name <> ?")
                .params(n.packageName(), packageId, n.packageName()).update();
        db.sql("UPDATE tour_package SET schedule = ? WHERE id = ?").params(n.datesOnRequest() ? "ON_REQUEST" : "FIXED", packageId).update();

        boolean changed = !changes.isEmpty();
        Decision decision = changed ? Decision.REVISION_APPLIED : Decision.NO_MATERIAL_CHANGE;
        changes.forEach(c -> reasons.add(c.op() + " " + c.path() + (c.outcome().equals("APPLIED") ? "" : " " + c.outcome())));
        var accepted = publisher.record(in, draftId, decision, reasons);
        for (var r : reviews) {
            String fingerprint = r[0] + ":" + packageId + ":" + r[2];
            publisher.review(r[0], r[1], packageId, draftId, fingerprint, r[3]);
            if (r.length > 4) {
                db.sql("UPDATE review_item SET payload = ?::jsonb WHERE fingerprint = ? AND status = 'OPEN'").params(r[4], fingerprint).update();
            }
        }
        if (changed) {
            db.sql("INSERT INTO change_set (id, package_id, draft_id, coverage, items, status) VALUES (?,?,?,?,?::jsonb,'APPLIED')")
                    .params(UUID.randomUUID(), packageId, draftId, coverage, publisher.write(changes)).update();
        }
        // A new revision records exactly which evidence stands behind the current state, changed or not.
        int next = db.sql("SELECT coalesce(max(revision_no), 0) + 1 FROM package_revision WHERE package_id = ?")
                .param(packageId).query(Integer.class).single();
        UUID revisionId = UUID.randomUUID();
        db.sql("INSERT INTO package_revision (id, package_id, revision_no, draft_id, snapshot, cause, actor) VALUES (?,?,?,?,?::jsonb,?,'system')")
                .params(revisionId, packageId, next, draftId, publisher.write(snapshot(packageId, variantId)), changed ? "REVISION" : "RECHECK").update();
        publisher.link(revisionId, accepted);
        if ("PUBLISHED".equals(current.get("publication_status"))) publisher.makePublic(packageId, "system");
        return new Outcome(decision, reasons, slug);
    }

    private void applyDepartures(UUID variantId, LocalDate today, List<LocalDate> newDates, List<Map.Entry<LocalDate, String>> oldDates,
                                 List<LocalDate> removed, String coverage, Input in, List<Change> changes, List<String[]> reviews) {
        var known = new LinkedHashMap<LocalDate, String>();
        oldDates.forEach(e -> known.put(e.getKey(), e.getValue()));
        // If any date in the new version failed verification, "missing" cannot be told apart from "unreadable".
        boolean unreadableDates = in.data().evidence().stream()
                .anyMatch(e -> e.fieldPath().startsWith("departures[") && !(e.quoteVerified() && e.bindingVerified()));
        String departureText = in.data().evidence().stream().filter(e -> e.fieldPath().startsWith("departures["))
                .map(e -> e.quote() == null ? "" : e.quote()).reduce("", (a, b) -> a + " " + b);

        for (var date : newDates) {
            if (date.isBefore(today)) continue;
            if (!known.containsKey(date)) {
                db.sql("INSERT INTO tour_departure (id, variant_id, departure_date, last_verified_at) VALUES (?,?,?, now()) "
                                + "ON CONFLICT (variant_id, departure_date) DO NOTHING")
                        .params(UUID.randomUUID(), variantId, Date.valueOf(date)).update();
                changes.add(new Change("ADD", "departure " + date, null, date.toString(), "APPLIED"));
            } else {
                if (!known.get(date).equals("CONFIRMED_IN_LATEST")) {
                    changes.add(new Change("CHANGE", "departure " + date, known.get(date), "CONFIRMED_IN_LATEST", "APPLIED"));
                }
                setPresence(variantId, date, "CONFIRMED_IN_LATEST", true);
            }
        }
        for (var date : removed) {
            boolean stillPrinted = mentions(departureText, date);
            String presence = coverage.equals("FULL_REPLACEMENT") && !unreadableDates && !stillPrinted
                    ? "WITHDRAWN_BY_SOURCE" : "NOT_IN_LATEST_RETAINED";
            if (!presence.equals(known.get(date))) {
                setPresence(variantId, date, presence, false);
                changes.add(new Change("REMOVE", "departure " + date, known.get(date), presence, "APPLIED"));
            }
            if (stillPrinted || unreadableDates) {
                reviews.add(new String[] {"DEPARTURE_UNCERTAIN", "S2", date.toString(), "Departure " + date + " could not be re-confirmed"});
            }
        }
    }

    private static boolean mentions(String text, LocalDate date) {
        String dayMonth = "(?<!\\d)0?" + date.getDayOfMonth() + "[-./]0?" + date.getMonthValue();
        return Pattern.compile(dayMonth + "(?:[-./]" + date.format(DateTimeFormatter.ofPattern("yyyy")) + "|(?![-./]?\\d))").matcher(text).find();
    }

    private void setPresence(UUID variantId, LocalDate date, String presence, boolean verifiedNow) {
        db.sql("UPDATE tour_departure SET source_presence = ?, last_verified_at = CASE WHEN ? THEN now() ELSE last_verified_at END "
                        + "WHERE variant_id = ? AND departure_date = ?")
                .params(presence, verifiedNow, variantId, Date.valueOf(date)).update();
    }

    private void applyFares(UUID variantId, List<Normalised.Fare> newFares, Normalised n, String newText,
                            List<Change> changes, List<String[]> reviews) {
        var old = db.sql("SELECT f.id, f.passenger_type, f.occupancy, f.age_min, f.age_max, f.amount_minor, f.tax_status, "
                        + "f.transport_fare_status, f.source_text, d.departure_date FROM fare_option f "
                        + "LEFT JOIN tour_departure d ON d.id = f.departure_id WHERE f.variant_id = ? AND f.publication_state = 'PUBLISHED'")
                .param(variantId).query().listOfRows();
        var matched = new ArrayList<String>();
        for (var row : old) {
            var day = (java.sql.Date) row.get("departure_date");
            if (day != null && day.toLocalDate().isBefore(LocalDate.now(clock))) continue; // past fares are history
            String key = row.get("passenger_type") + "|" + row.get("occupancy") + "|" + row.get("age_min") + "-" + row.get("age_max") + "|PER_PERSON"
                    + (day == null ? "" : "|" + day.toLocalDate());
            long before = (Long) row.get("amount_minor");
            var now = newFares.stream().filter(f -> f.key().equals(key)).findFirst().orElse(null);
            if (now == null) {
                // Keep it only if the very same price line is still in the new version.
                if (day == null && newText.contains(squash((String) row.get("source_text")))) continue;
                retire((UUID) row.get("id"), "WITHHELD");
                changes.add(new Change("REMOVE", "fare " + key, Long.toString(before), null, "APPLIED"));
                reviews.add(new String[] {"FARE_GONE", "S2", key, "Published fare " + key + " is not in the new version"});
                continue;
            }
            matched.add(key);
            boolean sameBasis = now.taxStatus().equals(row.get("tax_status")) && now.transportStatus().equals(row.get("transport_fare_status"));
            if (now.amountMinor() == before && sameBasis) continue;
            retire((UUID) row.get("id"), "RETIRED");
            if (Math.abs(now.amountMinor() - before) * 100 > before * priceChangePct) {
                // Too large to apply unseen; the old price is no longer supported either, so show neither.
                changes.add(new Change("CHANGE", "fare " + key, Long.toString(before), Long.toString(now.amountMinor()), "WITHHELD"));
                reviews.add(new String[] {"MATERIAL_CHANGE", "S2", key + ":" + now.amountMinor(),
                        "Fare " + key + " changed from ₹" + before / 100 + " to ₹" + now.amountMinor() / 100, publisher.write(now)});
            } else {
                publisher.insertFare(variantId, now);
                changes.add(new Change("CHANGE", "fare " + key, Long.toString(before), Long.toString(now.amountMinor()), "APPLIED"));
            }
        }
        for (var f : newFares) {
            if (matched.contains(f.key())) continue;
            // A fare withheld by an earlier large change stays withheld until a person has looked at it.
            boolean awaiting = db.sql("SELECT count(*) FROM review_item WHERE kind = 'MATERIAL_CHANGE' "
                            + "AND package_id = (SELECT package_id FROM package_variant WHERE id = ?) "
                            + "AND ((status = 'OPEN' AND position(? IN fingerprint) > 0) OR (status = 'DISMISSED' AND fingerprint LIKE '%' || ?))")
                    .params(variantId, f.key(), f.key() + ":" + f.amountMinor()).query(Long.class).single() > 0;
            if (awaiting) continue;
            publisher.insertFare(variantId, f);
            changes.add(new Change("ADD", "fare " + f.key(), null, Long.toString(f.amountMinor()), "APPLIED"));
        }
    }

    private void retire(UUID fareId, String state) {
        db.sql("UPDATE fare_option SET publication_state = ? WHERE id = ?").params(state, fareId).update();
    }

    /** Only verified itinerary and list entries ever reach here. Compared as JSON values, not text. */
    private void applyContent(UUID packageId, Normalised n, List<Change> changes, List<String[]> reviews) {
        String itineraryStatus = n.itinerary().isEmpty() ? "UNAVAILABLE" : n.itineraryComplete() ? "COMPLETE" : "PARTIAL";
        var content = new LinkedHashMap<String, Object>();
        content.put("itinerary", n.itinerary());
        content.put("inclusions", n.inclusions());
        content.put("exclusions", n.exclusions());
        content.forEach((column, value) -> {
            String envelope = publisher.write(Map.of("v", 1, "data", value));
            int updated = db.sql("UPDATE tour_package SET " + column + " = ?::jsonb, updated_at = now() WHERE id = ? AND "
                    + column + " IS DISTINCT FROM ?::jsonb").params(envelope, packageId, envelope).update();
            if (updated > 0) changes.add(new Change("CHANGE", column, null, null, "APPLIED"));
        });
        int duration = db.sql("UPDATE tour_package SET duration_days = ?, duration_note = ? WHERE id = ? AND duration_days <> ?")
                .params(n.durationDays(), n.durationNote(), packageId, n.durationDays()).update();
        if (duration > 0) changes.add(new Change("CHANGE", "durationDays", null, n.durationDays().toString(), "APPLIED"));
        db.sql("UPDATE tour_package SET itinerary_status = ? WHERE id = ?").params(itineraryStatus, packageId).update();
        if (itineraryStatus.equals("PARTIAL")) reviews.add(new String[] {"ITINERARY_PARTIAL", "S3", "itinerary", "Itinerary is partial"});
    }

    private Map<String, Object> snapshot(UUID packageId, UUID variantId) {
        var p = db.sql("SELECT name, duration_days FROM tour_package WHERE id = ?").param(packageId).query().singleRow();
        var departures = db.sql("SELECT departure_date::text FROM tour_departure WHERE variant_id = ? "
                + "AND source_presence <> 'WITHDRAWN_BY_SOURCE' ORDER BY 1").param(variantId).query(String.class).list();
        var fares = db.sql("SELECT passenger_type || '|' || occupancy AS fare, amount_minor FROM fare_option WHERE variant_id = ? "
                + "AND publication_state = 'PUBLISHED' ORDER BY 1").param(variantId).query().listOfRows();
        return Map.of("name", p.get("name"), "durationDays", p.get("duration_days"), "departures", departures, "fares", fares);
    }
}

package com.tripscout.publication;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tripscout.normalisation.Normalised;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The exception queue: list open items and act on them. Every action is audited. */
@Service
public class Reviews {
    public record Item(String id, String severity, String kind, String slug, String detail) {}

    public enum Action {
        /** Handled outside the system, nothing to change. */
        RESOLVE,
        /** Not a problem, or reject the proposed change; don't raise it again. */
        DISMISS,
        /** Publish the withheld new price (MATERIAL_CHANGE only). */
        ACCEPT_PRICE
    }

    private final JdbcClient db;
    private final Publisher publisher;
    private final ObjectMapper json;

    Reviews(JdbcClient db, Publisher publisher, ObjectMapper json) {
        this.db = db;
        this.publisher = publisher;
        this.json = json;
    }

    public List<Item> open() {
        return db.sql("SELECT left(r.id::text, 8), r.severity, r.kind, p.slug, r.detail FROM review_item r "
                        + "LEFT JOIN tour_package p ON p.id = r.package_id WHERE r.status = 'OPEN' ORDER BY r.severity, r.created_at, r.id")
                .query((rs, i) -> new Item(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5))).list();
    }

    /** @param idPrefix the id as listed; must match exactly one open item */
    @Transactional
    public void act(String idPrefix, Action action, String actor) {
        if (!idPrefix.matches("[0-9a-f-]{8,36}")) throw new IllegalArgumentException("Not an item id: " + idPrefix);
        var rows = db.sql("SELECT id, kind, package_id, draft_id, payload::text AS payload FROM review_item "
                + "WHERE status = 'OPEN' AND id::text LIKE ? FOR UPDATE").param(idPrefix + "%").query().listOfRows();
        if (rows.size() != 1) throw new IllegalArgumentException(rows.size() + " open items match " + idPrefix);
        var row = rows.getFirst();
        String kind = (String) row.get("kind");
        if (kind.equals("PROBATION")) throw new IllegalArgumentException("Probation items are approved with --command=approve --slug=...");
        if (action == Action.ACCEPT_PRICE) acceptPrice(row, actor);
        db.sql("UPDATE review_item SET status = ?, updated_at = now() WHERE id = ?")
                .params(action == Action.DISMISS ? "DISMISSED" : "RESOLVED", row.get("id")).update();
        db.sql("INSERT INTO audit_log (id, actor, action, entity_type, entity_id, detail) VALUES (?,?,?,'review_item',?,?::jsonb)")
                .params(UUID.randomUUID(), actor, action.name(), row.get("id"), publisher.write(Map.of("kind", kind))).update();
    }

    private void acceptPrice(Map<String, Object> row, String actor) {
        if (!"MATERIAL_CHANGE".equals(row.get("kind")) || row.get("payload") == null) {
            throw new IllegalArgumentException("Only a MATERIAL_CHANGE item holds a price to accept");
        }
        Normalised.Fare fare;
        try {
            fare = json.readValue((String) row.get("payload"), Normalised.Fare.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        UUID packageId = (UUID) row.get("package_id");
        UUID variantId = db.sql("SELECT id FROM package_variant WHERE package_id = ? AND variant_key = 'DEFAULT'")
                .param(packageId).query(UUID.class).single();
        // A newer version may have supplied this fare since; never show two prices for one basis.
        db.sql("UPDATE fare_option SET publication_state = 'RETIRED' WHERE variant_id = ? AND publication_state = 'PUBLISHED' "
                        + "AND passenger_type = ? AND occupancy = ? AND age_min IS NOT DISTINCT FROM ? AND age_max IS NOT DISTINCT FROM ? "
                        + "AND departure_id IS NOT DISTINCT FROM (SELECT id FROM tour_departure WHERE variant_id = ? AND departure_date = ?::date)")
                .params(variantId, fare.passengerType(), fare.occupancy(), fare.ageMin(), fare.ageMax(), variantId,
                        fare.departureDate() == null ? null : fare.departureDate().toString()).update();
        publisher.insertFare(variantId, fare);

        int next = db.sql("SELECT coalesce(max(revision_no), 0) + 1 FROM package_revision WHERE package_id = ?")
                .param(packageId).query(Integer.class).single();
        UUID revisionId = UUID.randomUUID();
        db.sql("INSERT INTO package_revision (id, package_id, revision_no, draft_id, snapshot, cause, actor) VALUES (?,?,?,?,?::jsonb,'ADMIN_EDIT',?)")
                .params(revisionId, packageId, next, row.get("draft_id"),
                        publisher.write(Map.of("acceptedFare", fare.key(), "amountMinor", fare.amountMinor())), actor).update();
        publisher.link(revisionId, db.sql("SELECT id FROM field_evidence WHERE draft_id = ? AND status = 'ACCEPTED'")
                .param(row.get("draft_id")).query(UUID.class).list());
        if (db.sql("SELECT publication_status = 'PUBLISHED' FROM tour_package WHERE id = ?").param(packageId).query(Boolean.class).single()) {
            publisher.makePublic(packageId, actor);
        }
    }
}

package com.tripscout.rating;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records which Google listing belongs to an operator. Always chosen by a person, never matched by name. */
@Service
public class GooglePlaceIds {
    private final JdbcClient db;

    GooglePlaceIds(JdbcClient db) {
        this.db = db;
    }

    static boolean valid(String placeId) {
        return placeId != null && placeId.matches("[A-Za-z0-9_-]{10,300}");
    }

    @Transactional
    public void set(String operatorSlug, String placeId, String actor) {
        if (!valid(placeId)) throw new IllegalArgumentException("Not a Google place ID: " + placeId);
        UUID operator = db.sql("UPDATE operator SET google_place_id = ?, updated_at = now() WHERE slug = ? RETURNING id")
                .params(placeId, operatorSlug).query(UUID.class).optional()
                .orElseThrow(() -> new IllegalArgumentException("No operator with slug " + operatorSlug));
        db.sql("INSERT INTO audit_log (id, actor, action, entity_type, entity_id, detail) "
                        + "VALUES (?, ?, 'SET_GOOGLE_PLACE', 'operator', ?, jsonb_build_object('placeId', ?::text))")
                .params(UUID.randomUUID(), actor, operator, placeId).update();
    }
}

package com.tripscout.publicapi;

import static com.tripscout.shared.Texts.normalise;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tripscout.publicapi.generated.PublicApi;
import com.tripscout.publicapi.generated.model.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.RestController;
import java.time.Duration;

/** Read-only. Shows only PUBLISHED packages and only today-or-later departures. */
@RestController
class PublicController implements PublicApi {
    private final JdbcClient db;
    private final ObjectMapper json;
    private final Clock clock;

    PublicController(JdbcClient db, ObjectMapper json, Clock clock) {
        this.db = db;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public ResponseEntity<SearchResult> search(String destination, String month, Integer maxPrice, String sort) {
        // All departure and fare filters apply to the same offer row (blueprint §3.6).
        var where = new StringBuilder("p.publication_status = 'PUBLISHED' AND o.departure_date >= :today");
        UUID place = null;
        if (destination != null && !destination.isBlank()) {
            place = resolvePlace(normalise(destination));
            if (place == null) return ok(new SearchResult(List.of(), 0));
            where.append(" AND EXISTS (SELECT 1 FROM package_place m WHERE m.package_id = p.id AND m.place_id = :place)");
        }
        LocalDate from = null;
        if (month != null) {
            YearMonth ym = YearMonth.parse(month);
            from = ym.atDay(1);
            where.append(" AND o.departure_date >= :from AND o.departure_date < :to");
        }
        if (maxPrice != null) where.append(" AND o.comparable AND o.amount_minor <= :max");

        var query = db.sql("""
                SELECT DISTINCT ON (p.id) p.id, p.slug, p.name, p.duration_days, p.verification_status, op.name AS operator, pl.name AS place,
                       o.departure_id, o.departure_date, o.amount_minor, o.currency, o.comparable, o.basis_code,
                       (SELECT count(DISTINCT x.departure_id) FROM search_offer x WHERE x.package_id = p.id AND x.departure_date >= :today) AS upcoming,
                       (SELECT min(x.departure_date) FROM search_offer x WHERE x.package_id = p.id AND x.departure_date >= :today) AS next_date
                FROM tour_package p
                JOIN operator op ON op.id = p.operator_id
                JOIN package_place pp ON pp.package_id = p.id AND pp.role = 'PRIMARY_DESTINATION'
                JOIN place pl ON pl.id = pp.place_id
                JOIN search_offer o ON o.package_id = p.id
                WHERE %s
                ORDER BY p.id, o.comparable DESC, CASE WHEN o.comparable THEN o.amount_minor END, o.departure_date
                """.formatted(where)).param("today", Date.valueOf(LocalDate.now(clock)));
        if (place != null) query = query.param("place", place);
        if (from != null) query = query.param("from", Date.valueOf(from)).param("to", Date.valueOf(from.plusMonths(1)));
        if (maxPrice != null) query = query.param("max", maxPrice * 100L);

        var items = new ArrayList<>(query.query((rs, i) -> item(rs)).list());
        // Non-comparable prices are never ranked: they sort last by price.
        Comparator<SearchItem> order = "PRICE".equals(sort)
                ? Comparator.comparingLong(s -> s.getCardOffer() == null ? Long.MAX_VALUE : s.getCardOffer().getPrice().getAmountMinor())
                : Comparator.comparing(SearchItem::getNextDepartureDate);
        items.sort(order.thenComparing(SearchItem::getSlug));
        return ok(new SearchResult(items, items.size()));
    }

    private static SearchItem item(ResultSet rs) throws SQLException {
        var item = new SearchItem(rs.getString("slug"), rs.getString("name"), rs.getString("operator"), rs.getInt("duration_days"),
                rs.getInt("upcoming"), rs.getString("verification_status"));
        item.setDestination(rs.getString("place"));
        item.setNextDepartureDate(rs.getDate("next_date").toLocalDate());
        if (rs.getBoolean("comparable")) {
            item.setCardOffer(new CardOffer(new Money(rs.getLong("amount_minor"), rs.getString("currency").strip()),
                    rs.getString("basis_code"), rs.getObject("departure_id", UUID.class), rs.getDate("departure_date").toLocalDate()));
        }
        return item;
    }

    private UUID resolvePlace(String query) {
        // Exact alias, then an alias inside the query ("kashmir tour from kolkata"), then fuzzy spelling.
        return db.sql("""
                SELECT place_id FROM place_alias
                WHERE normalized_alias = :q OR position(normalized_alias IN :q) > 0 OR similarity(normalized_alias, :q) > 0.45
                ORDER BY (normalized_alias = :q) DESC, (position(normalized_alias IN :q) > 0) DESC, similarity(normalized_alias, :q) DESC
                LIMIT 1""").param("q", query).query(UUID.class).optional().orElse(null);
    }

    @Override
    public ResponseEntity<PackageDetail> getPackage(String slug) {
        var row = db.sql("""
                SELECT p.id, p.operator_id, p.name, p.duration_days, p.duration_nights, p.verification_status, p.itinerary_status,
                       p.itinerary::text AS itinerary, p.inclusions::text AS inclusions, p.exclusions::text AS exclusions,
                       op.name AS operator, pl.name AS place
                FROM tour_package p JOIN operator op ON op.id = p.operator_id
                JOIN package_place pp ON pp.package_id = p.id AND pp.role = 'PRIMARY_DESTINATION' JOIN place pl ON pl.id = pp.place_id
                WHERE p.slug = ? AND p.publication_status = 'PUBLISHED'""").param(slug).query().listOfRows();
        if (row.isEmpty()) return ResponseEntity.notFound().build();
        var p = row.getFirst();
        UUID id = (UUID) p.get("id");

        var departures = db.sql("SELECT d.id, d.departure_date, d.departure_status, d.source_presence, d.last_verified_at FROM tour_departure d "
                        + "JOIN package_variant v ON v.id = d.variant_id WHERE v.package_id = ? AND d.departure_date >= ? AND d.source_presence <> 'WITHDRAWN_BY_SOURCE' ORDER BY d.departure_date")
                .params(id, Date.valueOf(LocalDate.now(clock)))
                .query((rs, i) -> {
                    var d = new Departure(rs.getObject("id", UUID.class), rs.getDate("departure_date").toLocalDate(), rs.getString("departure_status"));
                    d.setSourcePresence(rs.getString("source_presence"));
                    d.setLastVerifiedAt(rs.getTimestamp("last_verified_at").toInstant().atOffset(ZoneOffset.UTC));
                    return d;
                }).list();
        var fares = db.sql("SELECT f.*, d.departure_date AS fare_date FROM fare_option f JOIN package_variant v ON v.id = f.variant_id "
                        + "LEFT JOIN tour_departure d ON d.id = f.departure_id WHERE v.package_id = ? "
                        + "AND (d.id IS NULL OR (d.departure_date >= ? AND d.source_presence <> 'WITHDRAWN_BY_SOURCE')) "
                        + "AND f.publication_state = 'PUBLISHED' ORDER BY f.passenger_type, d.departure_date, f.amount_minor")
                .params(id, Date.valueOf(LocalDate.now(clock)))
                .query((rs, i) -> {
                    var f = new Fare(rs.getString("passenger_type"), rs.getString("occupancy"), rs.getString("pricing_basis"),
                            new Money(rs.getLong("amount_minor"), rs.getString("currency").strip()), rs.getString("tax_status"),
                            rs.getString("transport_fare_status"), rs.getBoolean("comparable"));
                    f.setAgeMin(rs.getObject("age_min", Integer.class));
                    f.setAgeMax(rs.getObject("age_max", Integer.class));
                    f.setSeatBasis(rs.getString("seat_basis"));
                    if (rs.getDate("fare_date") != null) f.setDepartureDate(rs.getDate("fare_date").toLocalDate());
                    f.setSourceText(rs.getString("source_text"));
                    return f;
                }).list();
        var itinerary = new ArrayList<ItineraryDay>();
        for (JsonNode day : data((String) p.get("itinerary"))) {
            var d = new ItineraryDay(day.get("day").asInt(), day.get("description").asText());
            d.setNightStay(day.path("nightStay").asText(null));
            itinerary.add(d);
        }
        var contacts = db.sql("SELECT type, value FROM operator_contact WHERE operator_id = ? ORDER BY type, value")
                .param(p.get("operator_id")).query((rs, i) -> new Contact(rs.getString("type"), rs.getString("value"))).list();

        var detail = new PackageDetail(slug, (String) p.get("name"), (String) p.get("operator"), (Integer) p.get("duration_days"),
                (String) p.get("verification_status"), (String) p.get("itinerary_status"), departures, fares, itinerary,
                strings((String) p.get("inclusions")), strings((String) p.get("exclusions")), contacts);
        detail.setDestination((String) p.get("place"));
        detail.setDurationNights((Integer) p.get("duration_nights"));
        return ok(detail);
    }

    private JsonNode data(String envelope) {
        try {
            return json.readTree(envelope).path("data");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private List<String> strings(String envelope) {
        var list = new ArrayList<String>();
        data(envelope).forEach(n -> list.add(n.asText()));
        return list;
    }

    private static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ZERO).cachePublic().sMaxAge(Duration.ofMinutes(5))).body(body);
    }
}

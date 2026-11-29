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
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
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
    private final Localiser localiser;

    PublicController(JdbcClient db, ObjectMapper json, Clock clock, Localiser localiser) {
        this.localiser = localiser;
        this.db = db;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public ResponseEntity<SearchResult> search(String locale, String destination, String month, String operator, String scope,
                                               Integer minDays, Integer maxDays, Integer maxPrice, String sort) {
        // All departure and fare filters apply to the same offer row (blueprint §3.6).
        var where = new StringBuilder("p.publication_status = 'PUBLISHED' AND o.departure_date >= :today");
        var params = new HashMap<String, Object>();
        params.put("today", Date.valueOf(LocalDate.now(clock)));
        if (destination != null && !destination.isBlank()) {
            UUID place = resolvePlace(normalise(destination));
            if (place == null) return ok(new SearchResult(List.of(), 0));
            where.append(" AND EXISTS (SELECT 1 FROM package_place m WHERE m.package_id = p.id AND m.place_id = :place)");
            params.put("place", place);
        }
        if (operator != null && !operator.isBlank()) {
            where.append(" AND op.slug = :operator");
            params.put("operator", operator);
        }
        // Every place abroad is typed COUNTRY; no Indian place is. Any other value of scope filters nothing.
        if ("INTERNATIONAL".equals(scope)) where.append(" AND pl.type = 'COUNTRY'");
        if ("DOMESTIC".equals(scope)) where.append(" AND pl.type <> 'COUNTRY'");
        if (minDays != null) {
            where.append(" AND p.duration_days >= :minDays");
            params.put("minDays", minDays);
        }
        if (maxDays != null) {
            where.append(" AND p.duration_days <= :maxDays");
            params.put("maxDays", maxDays);
        }
        // Dates and prices shown on a card must belong to the departures that matched.
        LocalDate shownFrom = LocalDate.now(clock);
        LocalDate shownTo = null;
        if (month != null && !month.isBlank()) {
            YearMonth ym = YearMonth.parse(month);
            if (ym.atDay(1).isAfter(shownFrom)) shownFrom = ym.atDay(1);
            shownTo = ym.plusMonths(1).atDay(1);
            where.append(" AND o.departure_date >= :from AND o.departure_date < :to");
            params.put("from", Date.valueOf(ym.atDay(1)));
            params.put("to", Date.valueOf(ym.plusMonths(1).atDay(1)));
        }
        if (maxPrice != null) {
            where.append(" AND o.comparable AND o.amount_minor <= :max");
            params.put("max", maxPrice * 100L);
        }

        // Best matching offer per package: the lowest comparable price, else the earliest departure.
        var matches = db.sql("""
                SELECT DISTINCT ON (p.id) p.id, p.slug, p.name, p.duration_days, p.duration_nights, p.verification_status,
                       op.name AS operator, op.slug AS operator_slug, pl.name AS place, pl.type = 'COUNTRY' AS international,
                       o.departure_id, o.departure_date, o.amount_minor, o.currency, o.comparable, o.basis_code
                FROM tour_package p
                JOIN operator op ON op.id = p.operator_id
                JOIN package_place pp ON pp.package_id = p.id AND pp.role = 'PRIMARY_DESTINATION'
                JOIN place pl ON pl.id = pp.place_id
                JOIN search_offer o ON o.package_id = p.id
                WHERE %s
                ORDER BY p.id, o.comparable DESC, CASE WHEN o.comparable THEN o.amount_minor END, o.departure_date
                """.formatted(where)).params(params).query((rs, i) -> Map.entry(rs.getObject("id", UUID.class), item(rs))).list();

        var items = new ArrayList<SearchItem>();
        for (var match : matches) {
            items.add(enrich(match.getKey(), match.getValue(), shownFrom, shownTo));
        }
        // Non-comparable prices are never ranked: they sort last by price.
        Comparator<SearchItem> order = "PRICE".equals(sort)
                ? Comparator.comparingLong(s -> s.getCardOffer() == null ? Long.MAX_VALUE : s.getCardOffer().getPrice().getAmountMinor())
                : Comparator.comparing(SearchItem::getNextDepartureDate);
        items.sort(order.thenComparing(SearchItem::getSlug));
        if ("bn".equals(locale)) localiser.search(items);
        return ok(new SearchResult(items, items.size()));
    }

    private static SearchItem item(ResultSet rs) throws SQLException {
        var item = new SearchItem(rs.getString("slug"), rs.getString("name"), rs.getString("operator"), rs.getInt("duration_days"),
                0, rs.getString("verification_status"));
        item.setOperatorSlug(rs.getString("operator_slug"));
        item.setDurationNights(rs.getObject("duration_nights", Integer.class));
        item.setDestination(rs.getString("place"));
        item.setInternational(rs.getBoolean("international"));
        if (rs.getBoolean("comparable")) {
            item.setCardOffer(new CardOffer(new Money(rs.getLong("amount_minor"), rs.getString("currency").strip()),
                    rs.getString("basis_code"), rs.getObject("departure_id", UUID.class), rs.getDate("departure_date").toLocalDate()));
        }
        return item;
    }

    private SearchItem enrich(UUID id, SearchItem item, LocalDate from, LocalDate to) {
        var departures = departures(id).stream()
                .filter(d -> !d.getDate().isBefore(from) && (to == null || d.getDate().isBefore(to))).toList();
        item.setDepartures(departures);
        item.setUpcomingDepartureCount(departures.size());
        item.setNextDepartureDate(departures.getFirst().getDate());
        item.setLastCheckedAt(departures.stream().map(Departure::getLastVerifiedAt).max(Comparator.naturalOrder()).orElse(null));
        item.setPlaces(places(id));
        twinPrice(id, from, to).ifPresent(item::setTwinPrice);
        twinPrice(id, item.getNextDepartureDate(), item.getNextDepartureDate().plusDays(1)).ifPresent(item::setNextTwinPrice);
        return item;
    }

    /** Lowest adult twin-sharing price among departures in [from, to), with the date it belongs to. */
    private Optional<TwinPrice> twinPrice(UUID packageId, LocalDate from, LocalDate to) {
        return db.sql("SELECT f.amount_minor, f.currency, f.tax_status, f.transport_fare_status, o.departure_date, f.transport_note, "
                        + "(SELECT min(f3.amount_minor) FROM search_offer o3 JOIN fare_option f3 ON f3.id = o3.fare_id WHERE o3.departure_id = o.departure_id "
                        + "AND f3.passenger_type = 'ADULT' AND f3.occupancy = 'TRIPLE') FROM search_offer o "
                        + "JOIN fare_option f ON f.id = o.fare_id WHERE o.package_id = ? AND o.departure_date >= ? AND o.departure_date < ? "
                        + "AND f.passenger_type = 'ADULT' AND f.occupancy = 'DOUBLE' ORDER BY f.amount_minor, o.departure_date LIMIT 1")
                .params(packageId, Date.valueOf(from), Date.valueOf(to == null ? LocalDate.of(9999, 1, 1) : to))
                .query((rs, i) -> {
                    var price = new TwinPrice(new Money(rs.getLong(1), rs.getString(2).strip()), rs.getString(3), rs.getString(4),
                            rs.getDate(5).toLocalDate());
                    price.setTransportNote(rs.getString(6));
                    long triple = rs.getLong(7);
                    if (!rs.wasNull()) price.setTriplePrice(new Money(triple, rs.getString(2).strip()));
                    return price;
                })
                .optional();
    }

    private List<Departure> departures(UUID packageId) {
        return db.sql("SELECT d.id, d.departure_date, d.departure_status, d.source_presence, d.last_verified_at FROM tour_departure d "
                        + "JOIN package_variant v ON v.id = d.variant_id WHERE v.package_id = ? AND d.departure_date >= ? "
                        + "AND d.source_presence <> 'WITHDRAWN_BY_SOURCE' ORDER BY d.departure_date")
                .params(packageId, Date.valueOf(LocalDate.now(clock)))
                .query((rs, i) -> {
                    var d = new Departure(rs.getObject("id", UUID.class), rs.getDate("departure_date").toLocalDate(), rs.getString("departure_status"));
                    d.setSourcePresence(rs.getString("source_presence"));
                    d.setLastVerifiedAt(rs.getTimestamp("last_verified_at").toInstant().atOffset(ZoneOffset.UTC));
                    return d;
                }).list();
    }

    private static final String NAME_BN = "(SELECT a.normalized_alias FROM place_alias a WHERE a.place_id = pl.id AND a.language = 'bn' LIMIT 1)";

    private List<PlaceRef> places(UUID packageId) {
        return db.sql("SELECT pl.slug, pl.name, " + NAME_BN + " AS bn FROM package_place pp JOIN place pl ON pl.id = pp.place_id "
                        + "WHERE pp.package_id = ? ORDER BY (pp.role = 'PRIMARY_DESTINATION') DESC, pl.name")
                .param(packageId).query((rs, i) -> {
                    var p = new PlaceRef(rs.getString("slug"), rs.getString("name"));
                    p.setNameBn(rs.getString("bn"));
                    return p;
                }).list();
    }

    @Override
    public ResponseEntity<List<Destination>> listDestinations(String locale) {
        var today = Date.valueOf(LocalDate.now(clock));
        var list = db.sql("SELECT pl.id, pl.slug, pl.name, pl.type = 'COUNTRY' AS international, " + NAME_BN + " AS bn, count(DISTINCT p.id) AS tours, "
                        + "count(DISTINCT o.departure_id) AS departures FROM place pl JOIN package_place pp ON pp.place_id = pl.id "
                        + "JOIN tour_package p ON p.id = pp.package_id AND p.publication_status = 'PUBLISHED' "
                        + "JOIN search_offer o ON o.package_id = p.id AND o.departure_date >= ? "
                        + "GROUP BY pl.id ORDER BY departures DESC, pl.name")
                .param(today).query((rs, i) -> {
                    var months = db.sql("SELECT to_char(o.departure_date, 'YYYY-MM') AS m, count(DISTINCT o.departure_id) AS c "
                                    + "FROM search_offer o JOIN package_place pp ON pp.package_id = o.package_id "
                                    + "JOIN tour_package p ON p.id = o.package_id AND p.publication_status = 'PUBLISHED' "
                                    + "WHERE pp.place_id = ? AND o.departure_date >= ? GROUP BY 1 ORDER BY 1")
                            .params(rs.getObject("id", UUID.class), today)
                            .query((m, j) -> new MonthCount(m.getString("m"), m.getInt("c"))).list();
                    var d = new Destination(rs.getString("slug"), rs.getString("name"), rs.getInt("tours"), rs.getInt("departures"), months);
                    d.setNameBn(rs.getString("bn"));
                    d.setInternational(rs.getBoolean("international"));
                    d.setAliases(db.sql("SELECT normalized_alias FROM place_alias WHERE place_id = ? ORDER BY 1")
                            .param(rs.getObject("id", UUID.class)).query(String.class).list());
                    return d;
                }).list();
        return ok(list);
    }

    @Override
    public ResponseEntity<List<Operator>> listOperators(String locale) {
        // An operator is listed if it has upcoming departures or tours with dates on request.
        var list = db.sql("SELECT op.id, op.slug, op.name, op.google_place_id, count(DISTINCT p.id) FILTER (WHERE d.id IS NOT NULL) AS tours, "
                        + "count(DISTINCT p.id) FILTER (WHERE p.schedule = 'ON_REQUEST') AS on_request, "
                        + "coalesce(max(d.last_verified_at), max(sd.last_seen_at)) AS checked "
                        + "FROM operator op JOIN tour_package p ON p.operator_id = op.id AND p.publication_status = 'PUBLISHED' "
                        + "JOIN source_document sd ON sd.id = p.source_document_id "
                        + "JOIN package_variant v ON v.package_id = p.id LEFT JOIN tour_departure d ON d.variant_id = v.id "
                        + "AND d.departure_date >= ? WHERE d.id IS NOT NULL OR p.schedule = 'ON_REQUEST' GROUP BY op.id ORDER BY op.name")
                .param(Date.valueOf(LocalDate.now(clock)))
                .query((rs, i) -> {
                    UUID id = rs.getObject("id", UUID.class);
                    String name = "bn".equals(locale) ? localiser.name(rs.getString("name")) : rs.getString("name");
                    var o = new Operator(rs.getString("slug"), name, rs.getInt("tours"), contacts(id));
                    o.setLastCheckedAt(rs.getTimestamp("checked").toInstant().atOffset(ZoneOffset.UTC));
                    o.setSourceUrls(db.sql("SELECT DISTINCT sd.url FROM source_document sd JOIN source s ON s.id = sd.source_id "
                            + "WHERE s.operator_id = ? AND sd.url IS NOT NULL ORDER BY 1").param(id).query(String.class).list());
                    o.setGooglePlaceId(rs.getString("google_place_id"));
                    o.setOnRequestCount(rs.getInt("on_request"));
                    return o;
                }).list();
        return ok(list);
    }

    @Override
    public ResponseEntity<List<OnRequestTour>> listOnRequest(String locale, String operator) {
        var params = new HashMap<String, Object>();
        String only = "";
        if (operator != null && !operator.isBlank()) {
            only = " AND op.slug = :operator";
            params.put("operator", operator);
        }
        var list = db.sql("SELECT p.id, p.slug, p.name, p.duration_days, op.name AS operator, op.slug AS operator_slug, sd.last_seen_at, "
                        + "EXISTS (SELECT 1 FROM package_place m JOIN place mp ON mp.id = m.place_id WHERE m.package_id = p.id "
                        + "AND m.role = 'PRIMARY_DESTINATION' AND mp.type = 'COUNTRY') AS international "
                        + "FROM tour_package p JOIN operator op ON op.id = p.operator_id JOIN source_document sd ON sd.id = p.source_document_id "
                        + "WHERE p.publication_status = 'PUBLISHED' AND p.schedule = 'ON_REQUEST'" + only + " ORDER BY op.name, p.name")
                .params(params).query((rs, i) -> {
                    UUID id = rs.getObject("id", UUID.class);
                    var t = new OnRequestTour(rs.getString("slug"), rs.getString("name"), rs.getString("operator"),
                            rs.getString("operator_slug"), rs.getInt("duration_days"), places(id));
                    t.setInternational(rs.getBoolean("international"));
                    t.setLastCheckedAt(rs.getTimestamp("last_seen_at").toInstant().atOffset(ZoneOffset.UTC));
                    db.sql("SELECT f.amount_minor, f.currency, f.tax_status, f.transport_fare_status FROM fare_option f "
                                    + "JOIN package_variant v ON v.id = f.variant_id WHERE v.package_id = ? AND f.publication_state = 'PUBLISHED' "
                                    + "AND f.passenger_type = 'ADULT' AND f.occupancy = 'DOUBLE' ORDER BY f.amount_minor LIMIT 1")
                            .param(id).query((f, j) -> {
                                t.setPrice(new Money(f.getLong(1), f.getString(2).strip()));
                                t.setTaxStatus(f.getString(3));
                                t.setTransportFareStatus(f.getString(4));
                                return t;
                            }).optional();
                    db.sql("SELECT min(f.amount_minor) FROM fare_option f JOIN package_variant v ON v.id = f.variant_id WHERE v.package_id = ? "
                                    + "AND f.publication_state = 'PUBLISHED' AND f.passenger_type = 'ADULT' AND f.occupancy = 'TRIPLE' HAVING count(*) > 0")
                            .param(id).query(Long.class).optional().ifPresent(a -> t.setTriplePrice(new Money(a, "INR")));
                    return t;
                }).list();
        if ("bn".equals(locale)) localiser.onRequest(list);
        return ok(list);
    }

    private List<Contact> contacts(Object operatorId) {
        return db.sql("SELECT type, value FROM operator_contact WHERE operator_id = ? ORDER BY type, value")
                .param(operatorId).query((rs, i) -> new Contact(rs.getString("type"), rs.getString("value"))).list();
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
    public ResponseEntity<PackageDetail> getPackage(String slug, String locale) {
        var row = db.sql("""
                SELECT p.id, p.operator_id, p.name, p.duration_days, p.duration_nights, p.verification_status, p.itinerary_status,
                       p.itinerary::text AS itinerary, p.inclusions::text AS inclusions, p.exclusions::text AS exclusions,
                       op.name AS operator, op.slug AS operator_slug, pl.name AS place, p.schedule,
                       (SELECT sd.last_seen_at FROM source_document sd WHERE sd.id = p.source_document_id) AS seen,
                       (SELECT sd.url FROM source_document sd WHERE sd.id = p.source_document_id) AS source_url
                FROM tour_package p JOIN operator op ON op.id = p.operator_id
                JOIN package_place pp ON pp.package_id = p.id AND pp.role = 'PRIMARY_DESTINATION' JOIN place pl ON pl.id = pp.place_id
                WHERE p.slug = ? AND p.publication_status = 'PUBLISHED'""").param(slug).query().listOfRows();
        if (row.isEmpty()) return ResponseEntity.notFound().build();
        var p = row.getFirst();
        UUID id = (UUID) p.get("id");

        var departures = departures(id);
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
                    f.setTransportNote(rs.getString("transport_note"));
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
        var contacts = contacts(p.get("operator_id"));

        var detail = new PackageDetail(slug, (String) p.get("name"), (String) p.get("operator"), (Integer) p.get("duration_days"),
                (String) p.get("verification_status"), (String) p.get("itinerary_status"), departures, fares, itinerary,
                strings((String) p.get("inclusions")), strings((String) p.get("exclusions")), contacts);
        detail.setDestination((String) p.get("place"));
        detail.setOperatorSlug((String) p.get("operator_slug"));
        detail.setSourceUrl((String) p.get("source_url"));
        detail.setPlaces(places(id));
        detail.setLastCheckedAt(departures.stream().map(Departure::getLastVerifiedAt).max(Comparator.naturalOrder()).orElse(null));
        detail.setDurationNights((Integer) p.get("duration_nights"));
        boolean onRequest = "ON_REQUEST".equals(p.get("schedule"));
        detail.setDatesOnRequest(onRequest);
        if (onRequest) detail.setLastCheckedAt(((java.sql.Timestamp) p.get("seen")).toInstant().atOffset(ZoneOffset.UTC));
        if ("bn".equals(locale)) localiser.detail(detail);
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

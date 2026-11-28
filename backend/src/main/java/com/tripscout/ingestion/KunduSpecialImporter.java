package com.tripscout.ingestion;

import static com.tripscout.shared.Texts.normalise;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tripscout.normalisation.Normalised;
import com.tripscout.normalisation.Normalised.Evidence;
import com.tripscout.normalisation.Normalised.FieldClass;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Imports Kundu Special's tour pages. One listing per (page, length, route); each date has its own fare.
 * Fare basis (amendment A5): adult, per person, twin sharing, GST extra, only while the rules page says so.
 */
@Service
public class KunduSpecialImporter {
    private static final Logger log = LoggerFactory.getLogger(KunduSpecialImporter.class);
    private static final String PARSER = "kundu-special-1";
    private static final Pattern PARTIAL_WORDS = Pattern.compile("(?i)\\((including[^()]*excluding[^()]*)\\)");
    private static final Pattern ROUTE_DAYS = Pattern.compile("(?i)Nights?\\s*/\\s*(\\d{1,2})\\s*Days"); // a total, not "Mysore (3 Days)"

    public record Summary(int listings, int unchanged, int processed, int vanished, int departures, int notOnSchedule) {}

    private record Group(String externalId, String pageUrl, String name, List<KunduSpecialSite.Departure> departures) {}

    private final JdbcClient db;
    private final ObjectMapper json;
    private final ListingImporter listings;
    private final Clock clock;

    KunduSpecialImporter(JdbcClient db, ObjectMapper json, ListingImporter listings, Clock clock) {
        this.db = db;
        this.json = json;
        this.listings = listings;
        this.clock = clock;
    }

    public Summary run(WebPages web) throws IOException, InterruptedException {
        String base = KunduSpecialSite.BASE;
        var rules = KunduSpecialSite.rules(web.get(base + "/rules-and-regulations/"));
        var schedule = KunduSpecialSite.schedule(web.get(base + "/date-of-journey/"));
        LocalDate today = LocalDate.now(clock);
        var found = new ArrayList<ListingImporter.Listing>();
        int notOnSchedule = 0;
        for (String url : KunduSpecialSite.tourLinks(web.get(base + "/tours/"))) {
            String html = web.get(url);
            for (var group : groups(url, KunduSpecialSite.tourPage(html), today)) {
                var data = normalised(group, rules, schedule);
                notOnSchedule += (int) data.fares().stream().filter(f -> "NOT_ON_SCHEDULE_PAGE".equals(f.evidence().note())).count();
                String raw = json.writeValueAsString(Map.of("name", group.name(), "departures", group.departures().stream()
                        .map(d -> Map.of("date", d.date().toString(), "quote", d.quote(), "route", d.route(), "itinerary", d.itinerary()))
                        .toList()));
                found.add(new ListingImporter.Listing(group.externalId(), group.pageUrl(), group.name(), data, raw,
                        html.getBytes(StandardCharsets.UTF_8), "html"));
            }
        }
        UUID operatorId = listings.operator("kundu-special", "Kundu Special");
        var result = listings.importAll(operatorId, base, PARSER, found);
        policies(operatorId, rules);
        var summary = new Summary(result.listings(), result.unchanged(), result.processed(), result.vanished(), result.departures(), notOnSchedule);
        log.info("Kundu Special import finished: {}", summary);
        return summary;
    }

    /** Upcoming departures of one page, grouped by length and the sequence of overnight stations. */
    private static List<Group> groups(String url, KunduSpecialSite.TourPage page, LocalDate today) {
        var groups = new LinkedHashMap<String, List<KunduSpecialSite.Departure>>();
        for (var d : page.departures()) {
            if (d.date().isBefore(today) || d.days() == null || page.heading() == null) continue;
            String stations = d.itinerary().stream().map(day -> normalise(day.station())).collect(Collectors.joining(">"));
            groups.computeIfAbsent(d.days() + "d-" + ListingImporter.sha256(stations).substring(0, 8), k -> new ArrayList<>()).add(d);
        }
        var result = new ArrayList<Group>();
        var used = new ArrayList<String>();
        groups.entrySet().stream()
                .sorted(Map.Entry.comparingByValue((a, b) -> a.getFirst().date().compareTo(b.getFirst().date())))
                .forEach(group -> {
                    String name = page.heading();
                    if (groups.size() > 1) name += ", " + group.getValue().getFirst().days() + " days";
                    String unique = name;
                    for (int route = 2; used.contains(unique); route++) unique = name + " (route " + route + ")";
                    used.add(unique);
                    result.add(new Group(url + "#" + group.getKey(), url, unique, group.getValue()));
                });
        return result;
    }

    private static Normalised normalised(Group listing, KunduSpecialSite.Rules rules, List<KunduSpecialSite.ScheduleRow> schedule) {
        var evidence = new ArrayList<Evidence>();
        var departures = new ArrayList<Normalised.Departure>();
        var fares = new ArrayList<Normalised.Fare>();
        var first = listing.departures().getFirst();
        evidence.add(new Evidence("operator.name", FieldClass.CRITICAL, "Kundu Special", "SITE_OWNER", 1, "Kundu Special", true, true));
        evidence.add(new Evidence("package.name", FieldClass.CRITICAL, listing.name(), "PAGE_HEADING", 1, first.title(), true, true));
        // The route line sometimes states a length too; if it differs from the Duration field, neither is trusted.
        boolean contradicts = listing.departures().stream().anyMatch(d -> ROUTE_DAYS.matcher(d.route()).results()
                .anyMatch(m -> Integer.parseInt(m.group(1)) != d.days()));
        evidence.add(new Evidence("package.durationDays", FieldClass.CRITICAL, first.days().toString(),
                contradicts ? "DURATION_CONTRADICTION" : "STATED", 1, first.quote() + " || " + first.route(), !contradicts, true));
        for (var d : listing.departures()) {
            var date = new Evidence("departures[" + d.date() + "].date", FieldClass.CRITICAL, d.date().toString(), "DATE_BLOCK", 1,
                    d.quote(), true, true);
            evidence.add(date);
            departures.add(new Normalised.Departure(d.date(), date));
            if (d.fareInr() == null) continue;
            boolean onSchedule = schedule.contains(new KunduSpecialSite.ScheduleRow(d.date(), d.days(), d.fareInr()));
            boolean basis = rules.supportsPerPersonTwinSharing();
            String note = !onSchedule ? "NOT_ON_SCHEDULE_PAGE" : basis ? "KUNDU_RULES_TWIN_SHARING" : "PRICE_BASIS_NOT_STATED";
            var fare = new Evidence("fares[ADULT|DOUBLE|" + d.date() + "].amount", FieldClass.CRITICAL, Long.toString(d.fareInr() * 100),
                    note, 1, d.quote() + (basis ? " || rules: " + rules.twinSharing() : ""), true, onSchedule && basis);
            evidence.add(fare);
            String route = d.route().toLowerCase().replaceAll("[^a-z]", "");
            boolean excludes = route.matches(".*excluding[a-z]*?(air|rail).*");
            boolean includes = route.matches(".*including[a-z]*?(air|rail).*");
            // "Including Goa - Agatti airfare & excluding Kolkata - Goa airfare": part in, part extra, in their words.
            String transport = includes && excludes ? "PARTIALLY_INCLUDED" : excludes ? "EXCLUDED" : includes ? "INCLUDED" : "UNKNOWN";
            Matcher words = PARTIAL_WORDS.matcher(d.route());
            String transportNote = transport.equals("PARTIALLY_INCLUDED") && words.find() ? words.group(1).strip() : null;
            fares.add(new Normalised.Fare("ADULT", "DOUBLE", null, null, null, d.fareInr() * 100,
                    rules.gst() != null ? "EXCLUDED" : "UNKNOWN", transport, fare, d.date(), transportNote));
        }
        // Shown as the operator publishes it. "Complete" only when it runs day 1..N for the stated N; some blocks give
        // a different length, or two itineraries one after the other, which the site presents with a note.
        boolean complete = first.itinerary().size() == first.days()
                && java.util.stream.IntStream.range(0, first.days()).allMatch(i -> first.itinerary().get(i).day() == i + 1);
        var itinerary = first.itinerary().stream().filter(day -> !day.text().isBlank())
                .map(day -> new Normalised.Day(day.day(), day.text(), day.station().matches("-+") ? null : day.station())).toList();
        var exclusions = new ArrayList<String>();
        if (rules.entryFees() != null) exclusions.add(rules.entryFees());
        if (first.sightseeingInr() > 0) exclusions.add("Sightseeing charge ₹" + first.sightseeingInr());
        var contacts = rules.phones().stream().map(p -> new Normalised.Contact("PHONE", p)).collect(Collectors.toList());
        contacts.add(new Normalised.Contact("WEBSITE", KunduSpecialSite.BASE));
        return new Normalised("Kundu Special", listing.name(), contradicts ? null : first.days(), "STATED", departures, fares, itinerary,
                complete && itinerary.size() == first.days(), List.of(), exclusions, contacts, evidence);
    }

    private void policies(UUID operatorId, KunduSpecialSite.Rules rules) {
        var all = new ArrayList<Map.Entry<String, String>>();
        if (rules.twinSharing() != null) all.add(Map.entry("ROOM_SHARING", rules.twinSharing()));
        if (rules.perPerson() != null) all.add(Map.entry("BOOKING", rules.perPerson()));
        if (rules.gst() != null) all.add(Map.entry("TAX", rules.gst()));
        rules.childCharges().forEach(c -> all.add(Map.entry("CHILD_CHARGES", c)));
        all.forEach(p -> db.sql("INSERT INTO operator_policy (operator_id, policy_type, source_text, source_url) VALUES (?,?,?,?) "
                        + "ON CONFLICT (operator_id, policy_type, source_text) DO NOTHING")
                .params(operatorId, p.getKey(), p.getValue(), KunduSpecialSite.BASE + "/rules-and-regulations/").update());
    }
}

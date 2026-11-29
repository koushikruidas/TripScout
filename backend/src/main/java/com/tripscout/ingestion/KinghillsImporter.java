package com.tripscout.ingestion;

import static com.tripscout.shared.Texts.squash;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Kinghills Travels' group tours. Each page carries the whole tour as data (the "data-page" attribute); no model
 * involved. Seat counts are not read.
 */
@Service
public class KinghillsImporter {
    private static final Logger log = LoggerFactory.getLogger(KinghillsImporter.class);
    static final String BASE = "https://www.kinghillstravels.com";
    private static final String NAME = "Kinghills Travels";

    public record Summary(int listings, int unchanged, int processed, int vanished, int departures, List<String> skipped) {}

    private final ListingImporter listings;
    private final ObjectMapper json;
    private final Clock clock;

    KinghillsImporter(ListingImporter listings, ObjectMapper json, Clock clock) {
        this.listings = listings;
        this.json = json;
        this.clock = clock;
    }

    public Summary run(WebPages web) throws IOException, InterruptedException {
        var pages = new LinkedHashMap<String, String>();
        Matcher m = Pattern.compile("/group-tours/([a-z0-9-]+)").matcher(data(web.get(BASE + "/group-tours")).toString());
        while (m.find()) {
            String url = BASE + m.group();
            if (!pages.containsKey(url)) pages.put(url, web.get(url));
        }
        return run(pages);
    }

    /** @param pages page address to its HTML */
    public Summary run(Map<String, String> pages) throws IOException {
        var found = new ArrayList<ListingImporter.Listing>();
        var skipped = new ArrayList<String>();
        for (var page : pages.entrySet()) {
            JsonNode props = data(page.getValue()).path("props");
            var tour = read(props);
            if (tour == null) {
                skipped.add(page.getKey().substring(page.getKey().lastIndexOf('/') + 1));
                continue;
            }
            // Only what describes this tour: seat counts, offers and related tours change without it changing.
            var raw = Map.of("url", page.getKey(), "title", props.path("tour").path("title").asText(), "itinerary", props.path("itinerary"),
                    "pricing", props.path("pricing"), "dates", props.path("departures").findValuesAsText("raw"));
            found.add(new ListingImporter.Listing(page.getKey(), page.getKey(), tour.packageName(), tour, json.writeValueAsString(raw),
                    page.getValue().getBytes(StandardCharsets.UTF_8), "html"));
        }
        var result = listings.importAll(listings.operator("kinghills-travels", NAME), BASE, "kinghills-1", found);
        var summary = new Summary(result.listings(), result.unchanged(), result.processed(), result.vanished(), result.departures(), skipped);
        log.info("Kinghills import finished: {}", summary);
        return summary;
    }

    private JsonNode data(String html) throws IOException {
        var holder = Jsoup.parse(html).selectFirst("[data-page]");
        return holder == null ? json.createObjectNode() : json.readTree(holder.attr("data-page"));
    }

    private static String clean(JsonNode node) {
        return squash(node.asText("").replace(' ', ' ')).strip();
    }

    private Normalised read(JsonNode props) {
        JsonNode tour = props.path("tour");
        String title = clean(tour.path("title"));
        if (title.isEmpty() || !clean(tour.path("type")).equalsIgnoreCase("Group Tour")) return null;
        String start = clean(tour.path("startingPoint"));
        String name = title + (start.isEmpty() ? "" : " (from " + start + ")");
        String durationLine = clean(tour.path("duration"));
        Matcher d = Pattern.compile("(?i)(\\d{1,2}) Days?").matcher(durationLine);
        Integer days = d.find() ? Integer.valueOf(d.group(1)) : null;

        var evidence = new ArrayList<Evidence>();
        evidence.add(new Evidence("operator.name", FieldClass.CRITICAL, NAME, "SITE_OWNER", 1, NAME, true, true));
        evidence.add(new Evidence("package.name", FieldClass.CRITICAL, name, "TITLE_AND_START", 1, title + " | starts " + start, true, true));
        evidence.add(new Evidence("package.durationDays", FieldClass.CRITICAL, days == null ? null : days.toString(), "STATED", 1, durationLine, days != null, true));

        var exclusions = new ArrayList<String>();
        props.path("exclusions").forEach(x -> exclusions.add(clean(x)));
        var inclusions = new ArrayList<String>();
        props.path("inclusions").forEach(x -> inclusions.add(clean(x)));
        String tax = exclusions.stream().anyMatch(x -> x.toUpperCase().contains("GST")) ? "EXCLUDED" : "UNKNOWN";

        LocalDate today = LocalDate.now(clock);
        var departures = new ArrayList<Normalised.Departure>();
        var surcharged = new ArrayList<LocalDate>();
        for (JsonNode departure : props.path("departures")) {
            String raw = departure.path("raw").asText("");
            if (!raw.matches("20\\d\\d-\\d\\d-\\d\\d")) continue;
            LocalDate date = LocalDate.parse(raw);
            if (date.isBefore(today)) continue;
            var e = new Evidence("departures[" + date + "].date", FieldClass.CRITICAL, raw, "DEPARTURE_LIST", 1, raw, true, true);
            evidence.add(e);
            departures.add(new Normalised.Departure(date, e));
            // A note with an amount on a date is a surcharge: the standard price doesn't apply to that date.
            if (departure.path("hikeTitle").asText("").matches("(?s).*\\d{3}.*")) surcharged.add(date);
        }
        if (departures.isEmpty()) return null;

        var fares = new ArrayList<Normalised.Fare>();
        for (JsonNode price : props.path("pricing")) {
            String occupancy = switch (clean(price.path("label"))) {
                case "Double" -> "DOUBLE";
                case "Triple" -> "TRIPLE";
                case "Single" -> "SINGLE";
                default -> null;
            };
            String shown = clean(price.path("price"));
            String digits = shown.replaceAll("[^0-9]", "");
            if (occupancy == null || digits.length() < 4) continue;
            long amount = Long.parseLong(digits) * 100;
            // With surcharged dates the price is recorded date by date, leaving those dates without one.
            List<LocalDate> dates = surcharged.isEmpty() ? java.util.Collections.singletonList(null)
                    : departures.stream().map(Normalised.Departure::date).filter(x -> !surcharged.contains(x)).toList();
            for (LocalDate date : dates) {
                var e = new Evidence("fares[ADULT|" + occupancy + (date == null ? "" : "|" + date) + "].amount", FieldClass.CRITICAL,
                        Long.toString(amount), "PRICING_PER_PERSON", 1, clean(price.path("label")) + " " + shown, true, true);
                evidence.add(e);
                fares.add(new Normalised.Fare("ADULT", occupancy, null, null, null, amount, tax, "UNKNOWN", e, date, null));
            }
        }

        var itinerary = new ArrayList<Normalised.Day>();
        for (JsonNode day : props.path("itinerary")) {
            var words = new ArrayList<String>();
            words.add(clean(day.path("title")));
            day.path("description").forEach(x -> words.add(clean(x)));
            words.removeIf(String::isEmpty);
            if (day.path("day").asInt() > 0 && !words.isEmpty()) itinerary.add(new Normalised.Day(day.path("day").asInt(), String.join(" · ", words), null));
        }
        var contacts = new ArrayList<Normalised.Contact>();
        String phone = clean(props.path("contact").path("phone")).replaceAll("[^+0-9]", "");
        if (phone.length() >= 10) contacts.add(new Normalised.Contact("PHONE", phone));
        contacts.add(new Normalised.Contact("WEBSITE", BASE));
        return new Normalised(NAME, name, days, "STATED", departures, fares, itinerary, days != null && itinerary.size() == days,
                inclusions, exclusions, contacts, evidence);
    }
}

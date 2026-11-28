package com.tripscout.ingestion;

import static com.tripscout.shared.Texts.squash;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tripscout.normalisation.Normalised;
import com.tripscout.normalisation.Normalised.Evidence;
import com.tripscout.normalisation.Normalised.FieldClass;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Himalayan Yatra's group departure pages: one listing per page, a fare per date, no model involved.
 * Domestic only (product owner). Their tours don't start in Kolkata, so the stated start town is part of the name.
 */
@Service
public class HimalayanYatraImporter {
    private static final Logger log = LoggerFactory.getLogger(HimalayanYatraImporter.class);
    static final String BASE = "https://www.himalayan-yatra.com";
    private static final String NAME = "Himalayan Yatra";
    private static final Pattern TOUR_LINK = Pattern.compile("href=[\"'](/tour/[a-z0-9-]+)[\"']");
    private static final Pattern RANGE = Pattern.compile("([A-Z][a-z]{2}) (\\d{1,2})\\s*[—–-]\\s*([A-Z][a-z]{2}) (\\d{1,2}), (20\\d\\d)");
    private static final List<String> MONTHS = List.of("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec");
    private static final Pattern FOREIGN = Pattern.compile("(?i)kailash|mansarovar|kathmandu|nepal|bhutan|tibet");

    public record Summary(int listings, int unchanged, int processed, int vanished, int departures, List<String> skipped) {}

    private final ListingImporter listings;
    private final ObjectMapper json;
    private final Clock clock;

    HimalayanYatraImporter(ListingImporter listings, ObjectMapper json, Clock clock) {
        this.listings = listings;
        this.json = json;
        this.clock = clock;
    }

    public Summary run(WebPages web) throws IOException, InterruptedException {
        var pages = new LinkedHashMap<String, String>();
        Matcher m = TOUR_LINK.matcher(web.get(BASE + "/fixed-departures"));
        while (m.find()) {
            String url = BASE + m.group(1);
            if (!pages.containsKey(url) && !FOREIGN.matcher(m.group(1)).find()) pages.put(url, web.get(url));
        }
        return run(pages);
    }

    /** @param pages page address to its HTML */
    public Summary run(Map<String, String> pages) throws IOException {
        var found = new ArrayList<ListingImporter.Listing>();
        var skipped = new ArrayList<String>();
        for (var page : pages.entrySet()) {
            Document doc = Jsoup.parse(page.getValue());
            var data = FOREIGN.matcher(page.getKey()).find() ? null : read(doc);
            if (data == null) {
                skipped.add(page.getKey().substring(page.getKey().lastIndexOf('/') + 1));
                continue;
            }
            String section = squash(doc.select("h1.tour-title, .tour-meta-badges, .tour-quick-info, #dates-prices, .inclusion-card, #itinerary").text())
                    .replaceAll("\\d+ seats left", "");
            found.add(new ListingImporter.Listing(page.getKey(), page.getKey(), data.packageName(), data,
                    json.writeValueAsString(Map.of("url", page.getKey(), "text", section)), page.getValue().getBytes(StandardCharsets.UTF_8), "html"));
        }
        var result = listings.importAll(listings.operator("himalayan-yatra", NAME), BASE, "himalayan-yatra-1", found);
        var summary = new Summary(result.listings(), result.unchanged(), result.processed(), result.vanished(), result.departures(), skipped);
        log.info("Himalayan Yatra import finished: {}", summary);
        return summary;
    }

    private Normalised read(Document doc) {
        Element heading = doc.selectFirst("h1.tour-title");
        var badges = doc.select(".meta-badge").eachText();
        String start = null;
        for (Element item : doc.select(".quick-info-item")) {
            if (item.select(".qi-label").text().equalsIgnoreCase("START")) start = squash(item.select(".qi-value").text());
        }
        // A departure from Chennai is not a tour for this site's travellers.
        if (heading == null || badges.size() < 2 || start == null || start.equalsIgnoreCase("Chennai")) return null;
        String region = squash(badges.get(0));
        String durationLine = squash(badges.get(1));
        Matcher d = Pattern.compile("(?i)(\\d{1,2})\\s*(?:Days?\\b|D\\b)").matcher(durationLine);
        Integer days = d.find() ? Integer.valueOf(d.group(1)) : null;
        String title = squash(heading.text());
        String name = title + " – " + region + " (from " + start + ")";

        var evidence = new ArrayList<Evidence>();
        evidence.add(new Evidence("operator.name", FieldClass.CRITICAL, NAME, "SITE_OWNER", 1, NAME, true, true));
        evidence.add(new Evidence("package.name", FieldClass.CRITICAL, name, "TITLE_REGION_AND_START", 1, title + " | " + region + " | START " + start, true, true));
        evidence.add(new Evidence("package.durationDays", FieldClass.CRITICAL, days == null ? null : days.toString(), "STATED", 1, durationLine, days != null, true));

        List<String> inclusions = items(doc, ".inclusion-card.included .inc-list");
        List<String> exclusions = items(doc, ".inclusion-card.excluded .inc-list");
        String in = String.join(" | ", inclusions).toLowerCase();
        String out = String.join(" | ", exclusions).toLowerCase();
        String tax = out.contains("gst") ? "EXCLUDED" : "UNKNOWN";
        Pattern ticket = Pattern.compile("airfare|air fare|flights?\\b|train ticket|train fare");
        String travel = Pattern.compile("(?:airfare|train)[^|]*(?:fare|ticket)").matcher(out).find() ? "EXCLUDED"
                : ticket.matcher(in).find() ? "INCLUDED" : "UNKNOWN";

        var departures = new ArrayList<Normalised.Departure>();
        var fares = new ArrayList<Normalised.Fare>();
        LocalDate today = LocalDate.now(clock);
        for (Element card : doc.select(".departure-card")) {
            String dateLine = squash(card.select(".dep-date-value").text());
            LocalDate date = startDate(dateLine);
            if (date == null || date.isBefore(today)) continue;
            var e = new Evidence("departures[" + date + "].date", FieldClass.CRITICAL, date.toString(), "DEPARTURE_CARD", 1, dateLine, true, true);
            evidence.add(e);
            departures.add(new Normalised.Departure(date, e));
            Matcher price = Pattern.compile("₹\\s*([\\d,]{4,})").matcher(card.select(".dep-price-current").text());
            if (price.find() && card.select(".dep-price-per").text().toLowerCase().contains("twin sharing")) {
                long amount = Long.parseLong(price.group(1).replace(",", "")) * 100;
                var fe = new Evidence("fares[ADULT|DOUBLE|" + date + "].amount", FieldClass.CRITICAL, Long.toString(amount), "PER_PERSON_TWIN_STATED", 1,
                        price.group() + " " + card.select(".dep-price-per").text(), true, true);
                evidence.add(fe);
                fares.add(new Normalised.Fare("ADULT", "DOUBLE", null, null, null, amount, tax, travel, fe, date, null));
            }
        }
        if (departures.isEmpty()) return null;

        var itinerary = new ArrayList<Normalised.Day>();
        for (Element day : doc.select(".itinerary-day")) {
            String words = squash(day.select(".day-description").text());
            if (!words.isBlank() && day.attr("data-day").matches("\\d{1,2}")) {
                itinerary.add(new Normalised.Day(Integer.parseInt(day.attr("data-day")), words, null));
            }
        }
        var contacts = new ArrayList<Normalised.Contact>();
        doc.select("a[href^=tel:]").stream().map(a -> a.attr("href").substring(4).strip()).distinct()
                .forEach(p -> contacts.add(new Normalised.Contact("PHONE", p)));
        contacts.add(new Normalised.Contact("WEBSITE", BASE));
        return new Normalised(NAME, name, days, "STATED", departures, fares, itinerary, days != null && itinerary.size() == days,
                inclusions, exclusions, contacts, evidence);
    }

    /** "Dec 27 — Jan 02, 2027": the year belongs to the last day, so a tour over New Year starts the year before. */
    static LocalDate startDate(String range) {
        Matcher m = RANGE.matcher(range);
        if (!m.find()) return null;
        int from = MONTHS.indexOf(m.group(1)) + 1;
        int to = MONTHS.indexOf(m.group(3)) + 1;
        try {
            return LocalDate.of(Integer.parseInt(m.group(5)) - (from > to ? 1 : 0), from, Integer.parseInt(m.group(2)));
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    /** Some pages use a list, others lines in paragraphs with tick marks. */
    private static List<String> items(Document doc, String selector) {
        var result = new ArrayList<String>();
        for (Element list : doc.select(selector)) {
            var blocks = list.select("li").isEmpty() ? list.select("p") : list.select("li");
            for (Element block : blocks) {
                for (String line : block.html().split("(?i)<br\\s*/?>")) {
                    String text = squash(Jsoup.parse(line).text().replace('\u00a0', ' ')).replaceFirst("^[✔✘✅❌•*-]\\s*", "").strip();
                    if (!text.isBlank()) result.add(text);
                }
            }
        }
        return result;
    }
}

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
 * Sweet Happy Journey's domestic tour pages: one listing per page, no model involved. Dates are written mostly
 * without a year; the season comes from the name of the current brochure the home page links to.
 */
@Service
public class SweetHappyImporter {
    private static final Logger log = LoggerFactory.getLogger(SweetHappyImporter.class);
    static final String BASE = "https://sweethappyjourney.com";
    private static final String NAME = "Sweet Happy Journey";
    private static final Pattern SEASON = Pattern.compile("/assets/brochure/[a-z0-9_]*?page_(20\\d\\d)_(\\d\\d)_[a-z0-9_]*\\.pdf");
    private static final Pattern TOUR_LINK = Pattern.compile("href=\"(?:" + Pattern.quote(BASE) + "/)?tour(?:\\?id=|/)([a-z0-9-]+)\"");
    private static final Pattern DATE = Pattern.compile(
            "(?i)(?<!\\d)(\\d{1,2})\\s*(?:st|nd|rd|th)?\\s*(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*[.,]*\\s*(20\\d\\d)?");
    private static final Pattern FARE = Pattern.compile("(?i)([\\d,]{4,})\\s*/-\\s*P/hd\\.?\\s*\\(\\s*([23])\\s*PAX in DBR\\s*\\)");
    private static final Pattern DURATION = Pattern.compile("(?i)^0?(\\d{1,2})\\s*days?$");
    private static final List<String> MONTHS = List.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec");

    public record Summary(int listings, int unchanged, int processed, int vanished, int departures, List<String> skipped) {}

    /** @param date null when the list contradicts itself at this point */
    record Written(LocalDate date, String text) {}

    private final ListingImporter listings;
    private final ObjectMapper json;
    private final Clock clock;

    SweetHappyImporter(ListingImporter listings, ObjectMapper json, Clock clock) {
        this.listings = listings;
        this.json = json;
        this.clock = clock;
    }

    public Summary run(WebPages web) throws IOException, InterruptedException {
        String home = web.get(BASE + "/");
        var pages = new LinkedHashMap<String, String>();
        Matcher m = TOUR_LINK.matcher(web.get(BASE + "/tours/domestic"));
        while (m.find()) {
            String url = BASE + "/tour/" + m.group(1);
            if (!pages.containsKey(url)) pages.put(url, web.get(url));
        }
        return run(home, pages);
    }

    /** @param pages page address to its HTML */
    public Summary run(String home, Map<String, String> pages) throws IOException {
        Matcher season = SEASON.matcher(home);
        if (!season.find()) throw new IOException("The home page no longer links a dated brochure, so the season is unknown");
        int firstYear = Integer.parseInt(season.group(1));
        String seasonSource = season.group();

        var found = new ArrayList<ListingImporter.Listing>();
        var skipped = new ArrayList<String>();
        for (var page : pages.entrySet()) {
            String url = page.getKey();
            var data = read(Jsoup.parse(page.getValue()), firstYear, seasonSource);
            if (data == null) {
                skipped.add(url.substring(url.lastIndexOf('/') + 1));
                continue;
            }
            // Only the tour section: the rest of the page changes without the tour changing.
            String section = squash(Jsoup.parse(page.getValue()).select(".tour-details-sec").text());
            found.add(new ListingImporter.Listing(url, url, data.packageName(), data,
                    json.writeValueAsString(Map.of("url", url, "season", seasonSource, "text", section)),
                    page.getValue().getBytes(StandardCharsets.UTF_8), "html"));
        }
        var result = listings.importAll(listings.operator("sweet-happy-journey", NAME), BASE, "sweet-happy-1", found);
        var summary = new Summary(result.listings(), result.unchanged(), result.processed(), result.vanished(), result.departures(), skipped);
        log.info("Sweet Happy Journey import finished: {}", summary);
        return summary;
    }

    /** @return null for pages with no upcoming fixed departure */
    private Normalised read(Document doc, int firstYear, String seasonSource) {
        Element heading = doc.selectFirst(".tour-details-sec h2.sec-title");
        String dateLine = box(doc, "Tour Dates");
        if (heading == null || dateLine == null) return null;
        String name = squash(heading.text());
        Element durationText = doc.selectFirst(".tour-details-sec p.sec-text");
        String durationLine = durationText == null ? null : squash(durationText.text());
        Matcher d = DURATION.matcher(durationLine == null ? "" : durationLine);
        Integer days = d.matches() ? Integer.valueOf(d.group(1)) : null;

        var evidence = new ArrayList<Evidence>();
        evidence.add(new Evidence("operator.name", FieldClass.CRITICAL, NAME, "SITE_OWNER", 1, NAME, true, true));
        evidence.add(new Evidence("package.name", FieldClass.CRITICAL, name, "PAGE_HEADING", 1, name, true, true));
        evidence.add(new Evidence("package.durationDays", FieldClass.CRITICAL, days == null ? null : days.toString(),
                days == null ? "DURATION_NOT_SINGLE" : "STATED", 1, durationLine, days != null, true));

        var departures = new ArrayList<Normalised.Departure>();
        LocalDate today = LocalDate.now(clock);
        for (Written written : dates(dateLine, firstYear)) {
            LocalDate date = written.date();
            var e = new Evidence("departures[" + (date == null ? written.text() : date) + "].date", FieldClass.CRITICAL,
                    date == null ? null : date.toString(), date == null ? "DATE_ORDER_CONTRADICTION" : "SEASON " + seasonSource,
                    1, dateLine, true, date != null);
            evidence.add(e);
            if (date != null && !date.isBefore(today)) departures.add(new Normalised.Departure(date, e));
        }
        if (departures.isEmpty()) return null;

        List<String> inclusions = items(doc, "Inclusions");
        List<String> exclusions = items(doc, "Exclusions");
        String excluded = String.join(" | ", exclusions).toLowerCase();
        String included = String.join(" | ", inclusions).toLowerCase();
        String tax = excluded.contains("gst") ? "EXCLUDED" : "UNKNOWN";
        Pattern ticket = Pattern.compile("(train|air|flight)\\s*(ticket|fare)");
        String travel = ticket.matcher(excluded).find() && !ticket.matcher(included).find() ? "EXCLUDED" : "UNKNOWN";

        var fares = new ArrayList<Normalised.Fare>();
        Element price = doc.selectFirst(".tour-details-sec .price-box");
        if (price != null) {
            String line = squash(price.text());
            Matcher f = FARE.matcher(line);
            while (f.find()) {
                long amount = Long.parseLong(f.group(1).replace(",", "")) * 100;
                String occupancy = f.group(2).equals("2") ? "DOUBLE" : "TRIPLE";
                var e = new Evidence("fares[ADULT|" + occupancy + "].amount", FieldClass.CRITICAL, Long.toString(amount),
                        "PERSONS_IN_DOUBLE_ROOM", 1, line, true, true);
                evidence.add(e);
                fares.add(new Normalised.Fare("ADULT", occupancy, null, null, null, amount, tax, travel, e, null, null));
            }
        }

        var contacts = new ArrayList<Normalised.Contact>();
        doc.select("a[href^=tel:]").stream().map(a -> a.attr("href").substring(4).strip()).distinct()
                .forEach(p -> contacts.add(new Normalised.Contact("PHONE", p.matches("91\\d{10}") ? "+" + p : p)));
        doc.select("a[href^=mailto:]").stream().map(a -> a.attr("href").substring(7).strip()).filter(e -> e.contains("@")).distinct()
                .forEach(p -> contacts.add(new Normalised.Contact("EMAIL", p)));
        contacts.add(new Normalised.Contact("WEBSITE", BASE));
        // They publish night stays per town, not a day-by-day plan, so no itinerary is made up from them.
        return new Normalised(NAME, name, days, "STATED", departures, fares, List.of(), false, inclusions, exclusions, contacts, evidence);
    }

    /**
     * A written year applies to the dates that follow; before any is written, April to December belong to the
     * season's first year and January to March to the next. A date earlier than the one before it is withheld,
     * together with the rest of the list, because the years can no longer be trusted.
     */
    static List<Written> dates(String line, int firstYear) {
        var result = new ArrayList<Written>();
        Integer year = null;
        LocalDate previous = null;
        boolean broken = false;
        Matcher m = DATE.matcher(line);
        while (m.find()) {
            int month = MONTHS.indexOf(m.group(2).toLowerCase()) + 1;
            if (m.group(3) != null) year = Integer.valueOf(m.group(3));
            else if (year != null && previous != null && month < previous.getMonthValue()) year = year + 1;
            int use = year != null ? year : month >= 4 ? firstYear : firstYear + 1;
            LocalDate date;
            try {
                date = LocalDate.of(use, month, Integer.parseInt(m.group(1)));
            } catch (DateTimeException invalid) {
                result.add(new Written(null, m.group().strip()));
                continue;
            }
            broken |= (previous != null && date.isBefore(previous)) || date.isAfter(LocalDate.of(firstYear + 1, 12, 31));
            result.add(new Written(broken ? null : date, m.group().strip()));
            if (!broken) previous = date;
        }
        return result;
    }

    private static Element boxElement(Document doc, String title) {
        for (Element box : doc.select(".tour-details-sec .white-box")) {
            Element h = box.selectFirst("h4");
            if (h != null && squash(h.text()).equalsIgnoreCase(title)) return box;
        }
        return null;
    }

    private static String box(Document doc, String title) {
        Element box = boxElement(doc, title);
        return box == null ? null : squash(box.text()).substring(title.length()).strip();
    }

    private static List<String> items(Document doc, String title) {
        Element box = boxElement(doc, title);
        if (box == null) return List.of();
        // Some pages list items as paragraphs, others as divs: take the innermost blocks either way.
        return box.select("p, li, div").stream().filter(e -> e != box && e.select("p, li, div").size() == 1)
                .map(e -> squash(e.text()).replaceFirst("^[-•*]\\s*", "")).filter(t -> !t.isBlank()).toList();
    }
}

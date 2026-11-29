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
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Wonder Vision's tour pages: one listing per page, no model involved. A page with a start date
 * ("Starts from: 27/03/2027") is a dated tour; one that prints nothing there is listed as "dates on request".
 */
@Service
public class WonderVisionImporter {
    private static final Logger log = LoggerFactory.getLogger(WonderVisionImporter.class);
    static final String BASE = "https://wondervision.in";
    private static final String NAME = "Wonder Vision";
    private static final List<String> CATEGORIES = List.of("incredible-india", "beautiful-asia", "wild-africa", "elegant-europe",
            "exotic-islands", "natural-wonders", "the-ladies-passport");
    private static final Pattern DATE = Pattern.compile("(?<!\\d)(\\d{1,2})/(\\d{1,2})/(20\\d\\d)(?!\\d)");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(\\d{5}) (\\d{5})(?!\\d)");

    public record Summary(int listings, int unchanged, int processed, int vanished, int departures, List<String> skipped) {}

    private final ListingImporter listings;
    private final ObjectMapper json;
    private final Clock clock;

    WonderVisionImporter(ListingImporter listings, ObjectMapper json, Clock clock) {
        this.listings = listings;
        this.json = json;
        this.clock = clock;
    }

    public Summary run(WebPages web) throws IOException, InterruptedException {
        var pages = new LinkedHashMap<String, String>();
        for (String category : CATEGORIES) {
            Matcher m = Pattern.compile("/package/" + category + "/[a-z0-9-]+/").matcher(web.get(BASE + "/package/" + category + "/"));
            while (m.find()) {
                String url = BASE + m.group();
                if (!pages.containsKey(url)) pages.put(url, web.get(url));
            }
        }
        return run(pages);
    }

    /** @param pages page address to its HTML */
    public Summary run(Map<String, String> pages) throws IOException {
        var found = new ArrayList<ListingImporter.Listing>();
        var skipped = new ArrayList<String>();
        for (var page : pages.entrySet()) {
            Document doc = Jsoup.parse(page.getValue());
            var data = read(doc);
            if (data == null) {
                skipped.add(page.getKey().replace(BASE + "/package/", ""));
                continue;
            }
            String section = squash(doc.select("[class*=packagepagetitle], [class*=packagepagedurationbox], [class*=itinerarytable], [class*=packagepricebox]").text());
            found.add(new ListingImporter.Listing(page.getKey(), page.getKey(), data.packageName(), data,
                    json.writeValueAsString(Map.of("url", page.getKey(), "text", section)), page.getValue().getBytes(StandardCharsets.UTF_8), "html"));
        }
        var result = listings.importAll(listings.operator("wonder-vision", NAME), BASE, "wonder-vision-1", found);
        var summary = new Summary(result.listings(), result.unchanged(), result.processed(), result.vanished(), result.departures(), skipped);
        log.info("Wonder Vision import finished: {}", summary);
        return summary;
    }

    /** @return null for pages whose printed start dates have all passed, or that aren't tour pages */
    private Normalised read(Document doc) {
        Element heading = doc.selectFirst("[class*=packagepagetitle]");
        Element box = doc.selectFirst("[class*=packagepricebox]");
        if (heading == null || box == null) return null;
        String boxText = squash(box.text().replace(' ', ' '));
        int from = boxText.indexOf("Starts from:");
        if (from < 0) return null;
        String dateLine = boxText.substring(from).replace("Book Now", "").strip();

        var details = new LinkedHashMap<String, String>();
        var days = new TreeMap<Integer, String>();
        // The page has a quick and a long version of the plan in separate tabs: only the first (quick) table is read.
        Element plan = null;
        for (Element row : doc.select("tr")) {
            Element key = row.selectFirst("[class*=paramcolumn]");
            Element value = row.selectFirst("[class*=detailscolumn]");
            if (key == null || value == null) continue;
            String label = squash(key.text());
            String words = squash(value.select("p").text().replace(' ', ' ').replace("​", ""));
            Matcher day = Pattern.compile("^Day (\\d{1,2})$").matcher(label);
            if (day.matches()) {
                if (plan == null) plan = row.closest("table");
                if (row.closest("table") != plan) continue;
                // The last day is often two rows (sightseeing, then departure): both are kept, in their words.
                // Some days are written only as a heading ("Happy Return").
                if (words.isBlank()) words = squash(value.text().replace('\u00a0', ' ').replace("\u200b", ""));
                if (!words.isBlank()) days.merge(Integer.parseInt(day.group(1)), words, (a, b) -> a.equals(b) ? a : a + " " + b);
            } else if (!words.isBlank()) {
                details.putIfAbsent(label, words);
            }
        }

        String title = squash(heading.text());
        String start = details.get("Starting Point");
        String end = details.get("Ending Point");
        // Their Gujarat page says it starts at Guwahati while day 1 is at Ahmedabad: then neither town is used.
        if (start != null && (days.isEmpty() || !mentions(days.firstEntry().getValue(), start))) {
            start = null;
            end = null;
            details.remove("Starting Point");
            details.remove("Ending Point");
        }
        // Product owner's correction (blueprint A12): the Gujarat page's start town is wrong; day 1 is at Ahmedabad.
        if (title(heading).startsWith("Gujarat") && start == null && !days.isEmpty() && mentions(days.firstEntry().getValue(), "Ahmedabad")) {
            start = "Ahmedabad";
            details.put("Starting Point", start);
        }
        boolean joined = start != null && end != null;
        // Titled by place, with where the tour is joined and left: travel to and from there is on top (blueprint A10).
        String name = title.replaceFirst("\\s*:.*$", "") + (joined ? " (" + start + " to " + end + ")" : start != null ? " (from " + start + ")" : "");
        String durationLine = squash(doc.select("[class*=packagepageduration]").text());
        Matcher d = Pattern.compile("(?i)(\\d{1,2}) Days").matcher(durationLine);
        Integer length = d.find() ? Integer.valueOf(d.group(1)) : null;

        var evidence = new ArrayList<Evidence>();
        evidence.add(new Evidence("operator.name", FieldClass.CRITICAL, NAME, "SITE_OWNER", 1, NAME, true, true));
        evidence.add(new Evidence("package.name", FieldClass.CRITICAL, name, "PAGE_HEADING_AND_START", 1, title + " | Starting Point " + start + " | Ending Point " + end, true, true));
        evidence.add(new Evidence("package.durationDays", FieldClass.CRITICAL, length == null ? null : length.toString(), "STATED", 1, durationLine, length != null, true));

        var departures = new ArrayList<Normalised.Departure>();
        LocalDate today = LocalDate.now(clock);
        Matcher dates = DATE.matcher(dateLine);
        while (dates.find()) {
            LocalDate date;
            try {
                date = LocalDate.of(Integer.parseInt(dates.group(3)), Integer.parseInt(dates.group(2)), Integer.parseInt(dates.group(1)));
            } catch (DateTimeException invalid) {
                continue;
            }
            var e = new Evidence("departures[" + date + "].date", FieldClass.CRITICAL, date.toString(), "STARTS_FROM", 1, dateLine, true, true);
            evidence.add(e);
            if (!date.isBefore(today)) departures.add(new Normalised.Departure(date, e));
        }
        // Nothing printed after the label means no date; something printed that is past or unreadable is not "on request".
        boolean onRequest = dateLine.replace("Starts from:", "").isBlank();
        if (departures.isEmpty() && !onRequest) return null;

        String tax = boxText.toLowerCase().contains("subjected to gst") ? "EXCLUDED" : "UNKNOWN";
        var fares = new ArrayList<Normalised.Fare>();
        Matcher fare = Pattern.compile("(?i)(Double|Triple) Sharing ₹\\s*([\\d,]{4,}) per person").matcher(boxText);
        while (fare.find()) {
            long amount = Long.parseLong(fare.group(2).replace(",", "")) * 100;
            String occupancy = fare.group(1).toUpperCase();
            var e = new Evidence("fares[ADULT|" + occupancy + "].amount", FieldClass.CRITICAL, Long.toString(amount), "PRICE_BOX", 1, fare.group(), true, true);
            evidence.add(e);
            fares.add(new Normalised.Fare("ADULT", occupancy, null, null, null, amount, tax, joined ? "EXCLUDED" : "UNKNOWN", e, null, null));
        }

        var inclusions = new ArrayList<String>();
        for (String label : List.of("Starting Point", "Ending Point", "Accommodation", "Meal Plan", "Transportation")) {
            if (details.containsKey(label)) inclusions.add(label + ": " + details.get(label));
        }
        var contacts = new ArrayList<Normalised.Contact>();
        Matcher phone = PHONE.matcher(doc.text());
        while (phone.find()) {
            var contact = new Normalised.Contact("PHONE", phone.group(1) + phone.group(2));
            if (!contacts.contains(contact)) contacts.add(contact);
        }
        contacts.add(new Normalised.Contact("WEBSITE", BASE));
        var itinerary = days.entrySet().stream().map(e -> new Normalised.Day(e.getKey(), e.getValue(), null)).toList();
        return new Normalised(NAME, name, length, "STATED", departures, fares, itinerary, length != null && itinerary.size() == length,
                inclusions, List.of(), contacts, evidence, onRequest);
    }

    private static String title(Element heading) {
        return squash(heading.text());
    }

    static boolean mentions(String firstDay, String town) {
        String day = firstDay.toLowerCase().replace("cochin", "kochi");
        String name = town.toLowerCase().replace("cochin", "kochi");
        return day.contains(name.substring(0, Math.min(5, name.length())));
    }
}

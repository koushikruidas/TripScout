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

/** Rocky Tour &amp; Travels' tour pages: length, fares and dates in three lines under the title. No model involved. */
@Service
public class RockyImporter {
    private static final Logger log = LoggerFactory.getLogger(RockyImporter.class);
    static final String BASE = "https://rockytourandtravels.com";
    private static final String NAME = "Rocky Tour & Travels";
    private static final String TERMS = BASE + "/terms-and-condition/";
    private static final Pattern DATE = Pattern.compile("(?<![\\d/])(\\d{1,2})/(\\d{1,2})(?:/(20\\d\\d|\\d\\d))?(?![\\d/])");
    private static final Pattern FARE = Pattern.compile(
            "(?i)(?:RS\\.?|INR)\\s*([\\d,]{4,})\\s*/-\\s*PER (ADULT|CHILD)\\s*\\(([^)]*)\\)");

    public record Summary(int listings, int unchanged, int processed, int vanished, int departures, List<String> skipped) {}

    private final ListingImporter listings;
    private final ObjectMapper json;
    private final Clock clock;

    RockyImporter(ListingImporter listings, ObjectMapper json, Clock clock) {
        this.listings = listings;
        this.json = json;
        this.clock = clock;
    }

    public Summary run(WebPages web) throws IOException, InterruptedException {
        var pages = new LinkedHashMap<String, String>();
        Matcher m = Pattern.compile("<loc>(" + Pattern.quote(BASE) + "/tour/[a-z0-9-]+/)</loc>").matcher(web.get(BASE + "/wp-sitemap-posts-tour-1.xml"));
        while (m.find()) pages.put(m.group(1), web.get(m.group(1)));
        return run(pages, web.get(TERMS));
    }

    /** @param pages page address to its HTML */
    public Summary run(Map<String, String> pages, String terms) throws IOException {
        String rules = squash(Jsoup.parse(terms).text().replace(' ', ' '));
        Matcher gst = Pattern.compile("(?i)\\d+% GST Applicable").matcher(rules);
        String gstLine = gst.find() ? gst.group() : null;
        // What their terms say the price covers, in their words, for every tour.
        Matcher covers = Pattern.compile("All inclusive viz[^(]*").matcher(rules);
        Matcher except = Pattern.compile("\\(except ([^.)]*?(?:charges|fees))[.)]").matcher(rules);
        List<String> inclusions = covers.find() ? List.of(covers.group().strip()) : List.of();
        var exclusions = new ArrayList<String>();
        if (except.find()) exclusions.add(except.group(1).strip());
        if (gstLine != null) exclusions.add(gstLine);
        var found = new ArrayList<ListingImporter.Listing>();
        var skipped = new ArrayList<String>();
        for (var page : pages.entrySet()) {
            Document doc = Jsoup.parse(page.getValue());
            var data = read(doc, gstLine, inclusions, exclusions);
            if (data == null) {
                skipped.add(page.getKey().replace(BASE + "/tour/", "").replace("/", ""));
                continue;
            }
            String section = squash(doc.select(".single-tour-inner h2, .package-meta").text());
            found.add(new ListingImporter.Listing(page.getKey(), page.getKey(), data.packageName(), data,
                    json.writeValueAsString(Map.of("url", page.getKey(), "text", section, "gst", String.valueOf(gstLine))),
                    page.getValue().getBytes(StandardCharsets.UTF_8), "html"));
        }
        var result = listings.importAll(listings.operator("rocky-tour-travels", NAME), BASE, "rocky-1", found);
        var summary = new Summary(result.listings(), result.unchanged(), result.processed(), result.vanished(), result.departures(), skipped);
        log.info("Rocky import finished: {}", summary);
        return summary;
    }

    private static String line(Document doc, String icon) {
        for (Element li : doc.select(".package-meta li")) {
            if (li.selectFirst("i.fa-" + icon) != null) return squash(li.text().replace(' ', ' '));
        }
        return null;
    }

    private Normalised read(Document doc, String gstLine, List<String> inclusions, List<String> exclusions) {
        Element heading = doc.selectFirst(".single-tour-inner h2");
        String length = line(doc, "clock");
        String priceLine = line(doc, "user-friends");
        String dateLine = line(doc, "calendar");
        if (heading == null || length == null || dateLine == null || priceLine == null) return null;
        String title = squash(heading.text().replace(' ', ' '));
        String name = title.replaceFirst("(?i)\\s*[–—-]\\s*\\d+\\s*(Days?|D|N).*$", "").strip();

        Matcher d = Pattern.compile("(?i)(?:\\d+\\s*N\\s*/\\s*)?(\\d{1,2})\\s*(?:Days?|D)\\b").matcher(length);
        Integer days = d.find() ? Integer.valueOf(d.group(1)) : null;
        // A title naming a different length means one of the two is wrong, so neither is used.
        Matcher inTitle = Pattern.compile("(?i)(\\d{1,2})\\s*Days?\\b").matcher(title);
        boolean conflict = days != null && inTitle.find() && Integer.parseInt(inTitle.group(1)) != days;
        if (conflict) days = null;

        var evidence = new ArrayList<Evidence>();
        evidence.add(new Evidence("operator.name", FieldClass.CRITICAL, NAME, "SITE_OWNER", 1, NAME, true, true));
        evidence.add(new Evidence("package.name", FieldClass.CRITICAL, name, "PAGE_HEADING", 1, title, true, true));
        evidence.add(new Evidence("package.durationDays", FieldClass.CRITICAL, days == null ? null : days.toString(),
                conflict ? "TITLE_AND_LENGTH_DISAGREE" : "STATED", 1, length, days != null, true));

        var departures = new ArrayList<Normalised.Departure>();
        LocalDate today = LocalDate.now(clock);
        for (LocalDate date : dates(dateLine)) {
            var e = new Evidence("departures[" + date + "].date", FieldClass.CRITICAL, date.toString(), "DATE_LINE", 1, dateLine, true, true);
            evidence.add(e);
            if (!date.isBefore(today)) departures.add(new Normalised.Departure(date, e));
        }
        if (departures.isEmpty()) return null;

        String tax = gstLine != null ? "EXCLUDED" : "UNKNOWN";
        // Their terms are unclear about train fare, so it stays unknown unless the price line adds air fare ("+ AIR FARE").
        String travel = priceLine.matches("(?i).*(AIR ?FARE EXTRA|\\+ *AIR ?FARE).*") ? "EXCLUDED" : "UNKNOWN";
        var fares = new ArrayList<Normalised.Fare>();
        Matcher f = FARE.matcher(priceLine);
        while (f.find()) {
            long amount = Long.parseLong(f.group(1).replace(",", "")) * 100;
            String who = f.group(3);
            String passenger = f.group(2).toUpperCase();
            String occupancy = "UNKNOWN";
            Integer min = null;
            Integer max = null;
            if (passenger.equals("ADULT")) {
                Matcher heads = Pattern.compile("(?i)([23]) PERSONS? IN").matcher(who);
                if (!heads.find()) continue;
                occupancy = heads.group(1).equals("2") ? "DOUBLE" : "TRIPLE";
            } else {
                Matcher ages = Pattern.compile("(?i)(\\d+)\\s*(?:YEARS?)?\\s*TO\\s*(BELOW)?\\s*(\\d+)").matcher(who);
                if (!ages.find()) continue;
                min = Integer.valueOf(ages.group(1));
                max = Integer.parseInt(ages.group(3)) - (ages.group(2) == null ? 0 : 1);
            }
            var e = new Evidence("fares[" + passenger + "|" + occupancy + "|" + min + "-" + max + "].amount", FieldClass.CRITICAL,
                    Long.toString(amount), "PRICE_LINE", 1, f.group(), true, true);
            evidence.add(e);
            fares.add(new Normalised.Fare(passenger, occupancy, min, max, null, amount, tax, travel, e, null, null));
        }

        // Some pages carry a "Tour Programme" table: Day N, then what happens.
        var itinerary = new ArrayList<Normalised.Day>();
        for (Element row : doc.select(".table-container table tr")) {
            var cells = row.select("td");
            if (cells.size() < 2) continue;
            Matcher day = Pattern.compile("(?i)^Day\\s*0?(\\d{1,2})$").matcher(squash(cells.get(0).text().replace('\u00a0', ' ')).strip());
            String words = squash(cells.get(1).text().replace('\u00a0', ' ')).strip();
            if (day.matches() && !words.isEmpty()) itinerary.add(new Normalised.Day(Integer.parseInt(day.group(1)), words, null));
        }

        var contacts = new ArrayList<Normalised.Contact>();
        doc.select("a[href^=tel:]").stream().map(a -> a.attr("href").substring(4).strip()).distinct()
                .forEach(p -> contacts.add(new Normalised.Contact("PHONE", p)));
        contacts.add(new Normalised.Contact("WEBSITE", BASE));
        return new Normalised(NAME, name, days, "STATED", departures, fares, itinerary, days != null && itinerary.size() == days, inclusions, exclusions, contacts, evidence);
    }

    /**
     * "21/9, 14/12/26, 25/1/27, 22/2": only from the first date with a written year, which then carries forward
     * (next year when the month goes back). Dates written before it have no year and are left out.
     */
    static List<LocalDate> dates(String line) {
        var result = new ArrayList<LocalDate>();
        Integer year = null;
        LocalDate previous = null;
        Matcher m = DATE.matcher(line);
        while (m.find()) {
            int month = Integer.parseInt(m.group(2));
            if (m.group(3) != null) year = m.group(3).length() == 2 ? 2000 + Integer.parseInt(m.group(3)) : Integer.parseInt(m.group(3));
            else if (year != null && previous != null && month < previous.getMonthValue()) year++;
            if (year == null) continue;
            LocalDate date;
            try {
                date = LocalDate.of(year, month, Integer.parseInt(m.group(1)));
            } catch (DateTimeException invalid) {
                continue;
            }
            // A written year that breaks the order means the years can no longer be trusted.
            if (previous != null && date.isBefore(previous)) break;
            previous = date;
            result.add(date);
        }
        return result;
    }
}

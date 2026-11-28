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

/** Ananya Special's tour pages: one listing per page. No model involved. */
@Service
public class AnanyaSpecialImporter {
    private static final Logger log = LoggerFactory.getLogger(AnanyaSpecialImporter.class);
    static final String BASE = "https://ananyaspecial.com";
    private static final String SITEMAP = BASE + "/tour-sitemap.xml";
    // "2026:" sets the year for what follows; a date may also carry its own ("20/12/26", "22/1/2027").
    private static final Pattern DATE_TOKEN = Pattern.compile("(20\\d\\d)\\s*:|(?<![\\d/])(\\d{1,2})/(\\d{1,2})(?:/(20\\d\\d|\\d\\d))?(?![\\d/])");
    private static final Pattern FARE = Pattern.compile("(?i)Per Head Rs\\.?\\s*([\\d,]+)\\s*/-\\s*\\(([^)]*)\\)(.*)");

    public record Summary(int listings, int unchanged, int processed, int vanished, int departures, List<String> skipped) {}

    private final ListingImporter listings;
    private final ObjectMapper json;
    private final Clock clock;

    AnanyaSpecialImporter(ListingImporter listings, ObjectMapper json, Clock clock) {
        this.listings = listings;
        this.json = json;
        this.clock = clock;
    }

    public Summary run(WebPages web) throws IOException, InterruptedException {
        var pages = new LinkedHashMap<String, String>();
        Matcher m = Pattern.compile("<loc>(" + Pattern.quote(BASE) + "/tour/[a-z0-9-]+/)</loc>").matcher(web.get(SITEMAP));
        while (m.find()) pages.put(m.group(1), web.get(m.group(1)));
        return run(pages);
    }

    /** @param pages page address to its HTML */
    public Summary run(Map<String, String> pages) throws IOException {
        var found = new ArrayList<ListingImporter.Listing>();
        var skipped = new ArrayList<String>();
        for (var page : pages.entrySet()) {
            Document doc = Jsoup.parse(page.getValue());
            Element canonical = doc.selectFirst("link[rel=canonical]");
            String url = canonical != null && canonical.attr("href").startsWith(BASE) ? canonical.attr("href") : page.getKey();
            var data = read(doc);
            if (data == null) {
                skipped.add(url.replace(BASE + "/tour/", "").replace("/", ""));
                continue;
            }
            found.add(new ListingImporter.Listing(url, url, data.packageName(), data,
                    json.writeValueAsString(Map.of("url", url, "text", squash(doc.select(".lower-content").text()))),
                    page.getValue().getBytes(StandardCharsets.UTF_8), "html"));
        }
        var result = listings.importAll(listings.operator("ananya-special", "Ananya Special"), BASE, "ananya-special-1", found);
        var summary = new Summary(result.listings(), result.unchanged(), result.processed(), result.vanished(), result.departures(), skipped);
        log.info("Ananya Special import finished: {}", summary);
        return summary;
    }

    /** @return null for pages with no upcoming fixed departure */
    private Normalised read(Document doc) {
        Element heading = doc.selectFirst(".page-title h2");
        String dateLine = field(doc, "Date Of Journey:");
        if (heading == null || dateLine == null) return null;
        String title = squash(heading.text());
        String name = title.replaceAll("(?i)\\s*[–-]?\\s*(\\d[\\d/]*\\s*(Days?|Nights?).*|\\(All AC.*)$", "").strip();
        String durationLine = field(doc, "Tour Duration:");
        Matcher d = Pattern.compile("^0?(\\d{1,2})\\s*Days?$", Pattern.CASE_INSENSITIVE).matcher(durationLine == null ? "" : durationLine);
        Integer days = d.matches() ? Integer.valueOf(d.group(1)) : null;

        var evidence = new ArrayList<Evidence>();
        evidence.add(new Evidence("operator.name", FieldClass.CRITICAL, "Ananya Special", "SITE_OWNER", 1, "Ananya Special", true, true));
        evidence.add(new Evidence("package.name", FieldClass.CRITICAL, name, "PAGE_HEADING", 1, title, true, true));
        evidence.add(new Evidence("package.durationDays", FieldClass.CRITICAL, days == null ? null : days.toString(),
                days == null ? "DURATION_NOT_SINGLE" : "STATED", 1, durationLine, days != null, true));

        var departures = new ArrayList<Normalised.Departure>();
        LocalDate today = LocalDate.now(clock);
        for (LocalDate date : dates(dateLine)) {
            var e = new Evidence("departures[" + date + "].date", FieldClass.CRITICAL, date.toString(), "DATE_OF_JOURNEY", 1, dateLine, true, true);
            evidence.add(e);
            if (!date.isBefore(today)) departures.add(new Normalised.Departure(date, e));
        }
        if (departures.isEmpty()) return null;

        var fares = new ArrayList<Normalised.Fare>();
        for (Element li : doc.select(".post-meta2 li")) {
            String line = squash(li.text());
            Matcher f = FARE.matcher(line);
            if (!f.find()) continue;
            long amount = Long.parseLong(f.group(1).replace(",", "")) * 100;
            String who = f.group(2);
            String rest = f.group(3).toLowerCase();
            Matcher ages = Pattern.compile("(?i)(\\d+) To (\\d+) Years").matcher(who);
            Matcher heads = Pattern.compile("(?i)([23]) Persons In DBR").matcher(who);
            String passenger;
            String occupancy;
            Integer min = null;
            Integer max = null;
            if (ages.find()) {
                passenger = "CHILD";
                occupancy = "UNKNOWN";
                min = Integer.valueOf(ages.group(1));
                max = Integer.valueOf(ages.group(2));
            } else if (heads.find()) {
                passenger = "ADULT";
                occupancy = heads.group(1).equals("2") ? "DOUBLE" : "TRIPLE";
            } else {
                continue;
            }
            var e = new Evidence("fares[" + passenger + "|" + occupancy + "|" + min + "-" + max + "].amount", FieldClass.CRITICAL,
                    Long.toString(amount), "PERSONS_IN_DOUBLE_ROOM", 1, line, true, true);
            evidence.add(e);
            fares.add(new Normalised.Fare(passenger, occupancy, min, max, null, amount,
                    rest.contains("gst") && rest.contains("+") ? "EXCLUDED" : "UNKNOWN",
                    rest.matches(".*\\+\\s*(air|train).*fare.*") ? "EXCLUDED" : "UNKNOWN", e, null, null));
        }

        var itinerary = new ArrayList<Normalised.Day>();
        for (Element quote : doc.select(".lower-content blockquote")) {
            Element text = quote.selectFirst(".quote-text");
            Element label = quote.selectFirst("span.icon");
            Matcher number = Pattern.compile("(\\d{1,2})").matcher(label == null ? "" : label.text());
            if (text == null || !number.find() || squash(text.text()).equalsIgnoreCase("Coming Soon")) continue;
            itinerary.add(new Normalised.Day(Integer.parseInt(number.group(1)), squash(text.text()), null));
        }
        boolean complete = days != null && itinerary.size() == days;

        var contacts = new ArrayList<Normalised.Contact>();
        doc.select("a[href^=tel:]").stream().map(a -> a.attr("href").substring(4).strip()).distinct()
                .forEach(p -> contacts.add(new Normalised.Contact("PHONE", p)));
        doc.select("a[href^=mailto:]").stream().map(a -> a.attr("href").substring(7).strip()).distinct()
                .forEach(p -> contacts.add(new Normalised.Contact("EMAIL", p)));
        contacts.add(new Normalised.Contact("WEBSITE", BASE));
        return new Normalised("Ananya Special", name, days, "STATED", departures, fares, itinerary, complete,
                List.of(), List.of(), contacts, evidence);
    }

    static List<LocalDate> dates(String line) {
        var result = new ArrayList<LocalDate>();
        Integer year = null;
        Matcher m = DATE_TOKEN.matcher(line);
        while (m.find()) {
            if (m.group(1) != null) {
                year = Integer.valueOf(m.group(1));
                continue;
            }
            if (m.group(4) != null) year = m.group(4).length() == 2 ? 2000 + Integer.parseInt(m.group(4)) : Integer.parseInt(m.group(4));
            if (year == null) continue;
            try {
                LocalDate date = LocalDate.of(year, Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)));
                if (!result.contains(date)) result.add(date);
            } catch (DateTimeException invalid) {
                log.warn("Unreadable date {} ignored", m.group());
            }
        }
        return result;
    }

    private static String field(Document doc, String label) {
        for (Element li : doc.select("ul.post-meta li")) {
            String text = squash(li.text());
            if (text.startsWith(label)) return text.substring(label.length()).strip();
        }
        return null;
    }
}

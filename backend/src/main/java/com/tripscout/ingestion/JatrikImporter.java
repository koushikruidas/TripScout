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

/** Jatrik Travel Agency's package pages: one listing per page, no model involved. */
@Service
public class JatrikImporter {
    private static final Logger log = LoggerFactory.getLogger(JatrikImporter.class);
    static final String BASE = "https://www.jatriktravel.com";
    private static final String NAME = "Jatrik Travel Agency";
    private static final Pattern TOUR_LINK = Pattern.compile("package-details\\.php\\?tour=[A-Za-z0-9=]+");
    private static final Pattern DATE_LIKE = Pattern.compile("(?<![\\d./-])\\d{1,2}[./-]+\\d{1,2}[./-]+\\d+");
    private static final Pattern DATE = Pattern.compile("(\\d{1,2})[./-]+(\\d{1,2})[./-]+(20\\d\\d|\\d\\d)");
    private static final Pattern FARE = Pattern.compile("(?i)RS\\.?[\\s:-]*([\\d,]{4,})\\s*/-\\s*PER (ADULT|CHILD)\\s*\\(([^)]*)\\)");
    private static final Pattern DAY = Pattern.compile("(?i)(?:\\bDAY\\s*-?\\s*0?(\\d{1,2})(?!\\d)\\s*[-:–]?|\\b(\\d{1,2})\\s*(?:st|nd|rd|th)\\s*(?:Day|Date)\\b\\s*[-:–]?)");

    private static final Pattern LISTS = Pattern.compile(
            "(?i)Package\\s+Includes?\\b\\s*[:–-]?(.*?)(?:Package\\s+)?Excludes?\\b\\s*[:–-]?(.*)$");

    public record Summary(int listings, int unchanged, int processed, int vanished, int departures, List<String> skipped) {}

    private final ListingImporter listings;
    private final ObjectMapper json;
    private final Clock clock;

    JatrikImporter(ListingImporter listings, ObjectMapper json, Clock clock) {
        this.listings = listings;
        this.json = json;
        this.clock = clock;
    }

    public Summary run(WebPages web) throws IOException, InterruptedException {
        var pages = new LinkedHashMap<String, String>();
        Matcher m = TOUR_LINK.matcher(web.get(BASE + "/domestic-package.php"));
        while (m.find()) {
            String url = BASE + "/" + m.group();
            if (!pages.containsKey(url)) pages.put(url, web.get(url));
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
                skipped.add(page.getKey().substring(page.getKey().indexOf('=') + 1));
                continue;
            }
            // Only this package: the rest of the page changes without it changing.
            found.add(new ListingImporter.Listing(page.getKey(), page.getKey(), data.packageName(), data,
                    json.writeValueAsString(Map.of("url", page.getKey(), "text", packageText(doc))),
                    page.getValue().getBytes(StandardCharsets.UTF_8), "html"));
        }
        var result = listings.importAll(listings.operator("jatrik-travel-agency", NAME), BASE, "jatrik-1", found);
        var summary = new Summary(result.listings(), result.unchanged(), result.processed(), result.vanished(), result.departures(), skipped);
        log.info("Jatrik import finished: {}", summary);
        return summary;
    }

    /** From the package title to the help box: below that the page lists other tours, which change independently. */
    private static String packageText(Document doc) {
        String all = squash(doc.text().replace('\u00a0', ' '));
        int from = Math.max(all.indexOf("Package Details"), 0);
        int to = all.indexOf("Help & Support", from);
        return all.substring(from, to < 0 ? all.length() : to);
    }

    /** @return null for pages with no upcoming fixed departure */
    private Normalised read(Document doc) {
        Element heading = doc.selectFirst(".company-package-details h3");
        if (heading == null) return null;
        String text = packageText(doc);
        Matcher info = Pattern.compile("Quick Info\\s*Date(.*?)Duration of the Tour:\\s*(.*?)(?:Best Season|Nearest|Book Now|$)").matcher(text);
        if (!info.find()) return null;
        String dateLine = info.group(1).strip();
        String durationLine = info.group(2).strip();
        String title = squash(heading.text().replace('\u00a0', ' '));
        String name = titleCase(title.replaceFirst("(?i)^The Best of\\s+", ""));
        Matcher d = Pattern.compile("(?i)(\\d{1,2})\\s*Days?\\b").matcher(durationLine);
        Integer days = d.find() ? Integer.valueOf(d.group(1)) : null;

        var evidence = new ArrayList<Evidence>();
        evidence.add(new Evidence("operator.name", FieldClass.CRITICAL, NAME, "SITE_OWNER", 1, NAME, true, true));
        evidence.add(new Evidence("package.name", FieldClass.CRITICAL, name, "PAGE_HEADING", 1, title, true, true));
        evidence.add(new Evidence("package.durationDays", FieldClass.CRITICAL, days == null ? null : days.toString(),
                "STATED", 1, durationLine, days != null, true));

        var departures = new ArrayList<Normalised.Departure>();
        LocalDate today = LocalDate.now(clock);
        Matcher token = DATE_LIKE.matcher(dateLine);
        while (token.find()) {
            LocalDate date = date(token.group());
            var e = new Evidence("departures[" + (date == null ? token.group() : date) + "].date", FieldClass.CRITICAL,
                    date == null ? null : date.toString(), date == null ? "UNREADABLE_DATE" : "DATE_BOX", 1, dateLine, true, date != null);
            evidence.add(e);
            if (date != null && !date.isBefore(today) && departures.stream().noneMatch(x -> x.date().equals(date))) {
                departures.add(new Normalised.Departure(date, e));
            }
        }
        if (departures.isEmpty()) return null;

        int from = text.indexOf(" Price ");
        int itineraryAt = text.indexOf("Itinerary", from + 1);
        int end = text.indexOf("Quick Info");
        int locationAt = text.lastIndexOf(" Location ", end);
        String price = from < 0 ? "" : text.substring(from, itineraryAt > from ? itineraryAt : end);
        String tax = price.matches("(?is).*G\\s*S\\s*T\\s+EXCLUDED.*") ? "EXCLUDED" : "UNKNOWN";
        Matcher except = Pattern.compile("(?i)ALL RATES?(?: ARE)? EXCEPT[^.)]*?(?:AIR|TRAIN) FARE(?:\\s*/\\s*(?:AIR|TRAIN) (?:FARE|FOOD))*").matcher(price);
        String exceptLine = except.find() ? except.group() : null;
        String travel = exceptLine == null ? "UNKNOWN" : "EXCLUDED";

        var fares = new ArrayList<Normalised.Fare>();
        Matcher f = FARE.matcher(price);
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
                    Long.toString(amount), "PRICE_BOX", 1, f.group(), true, true);
            evidence.add(e);
            fares.add(new Normalised.Fare(passenger, occupancy, min, max, null, amount, tax, travel, e, null, null));
        }

        String plan = itineraryAt < 0 ? "" : text.substring(itineraryAt, locationAt > itineraryAt ? locationAt : end);
        // Some pages put "Package Includes / Excludes" lists after the day-wise plan.
        Matcher lists = LISTS.matcher(plan);
        List<String> inclusions = List.of();
        var exclusions = new ArrayList<String>();
        if (exceptLine != null) exclusions.add(exceptLine);
        if (lists.find()) {
            inclusions = numbered(lists.group(1));
            exclusions.addAll(numbered(lists.group(2)));
            plan = plan.substring(0, lists.start());
        }
        var itinerary = itinerary(plan);
        boolean complete = days != null && itinerary.size() == days;

        var contacts = new ArrayList<Normalised.Contact>();
        Matcher call = Pattern.compile("For booking assistance call us([\\d\\s;/]+)").matcher(squash(doc.text()));
        if (call.find()) {
            for (String number : call.group(1).split("[;/]")) {
                if (number.strip().matches("\\d{10}")) contacts.add(new Normalised.Contact("PHONE", number.strip()));
            }
        }
        contacts.add(new Normalised.Contact("WEBSITE", BASE));
        return new Normalised(NAME, name, days, "STATED", departures, fares, itinerary, complete,
                inclusions, exclusions, contacts, evidence);
    }

    static List<String> numbered(String text) {
        var result = new ArrayList<String>();
        for (String item : text.replaceAll("\\*\\*.*", "").split("(?<!\\d)(?<!\\d\\.)(?:\\(\\s*)?\\d{1,2}\\s*[.)](?!\\d)\\s*\\)?")) {
            String clean = item.replaceAll("^[\\s:–.-]+|[\\s(]+$", "").strip();
            if (!clean.isBlank()) result.add(clean);
        }
        return result;
    }

    static LocalDate date(String token) {
        Matcher m = DATE.matcher(token);
        if (!m.matches()) return null;
        int year = Integer.parseInt(m.group(3));
        try {
            return LocalDate.of(year < 100 ? 2000 + year : year, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    /** Days written "DAY 01 :" or "1 st Day-". A repeated or out-of-range number means the plan can't be trusted. */
    static List<Normalised.Day> itinerary(String text) {
        Matcher m = DAY.matcher(text);
        var marks = new ArrayList<int[]>();
        while (m.find()) {
            marks.add(new int[] {Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2)), m.start(), m.end()});
        }
        var days = new TreeMap<Integer, String>();
        for (int i = 0; i < marks.size(); i++) {
            String words = text.substring(marks.get(i)[2], i + 1 < marks.size() ? marks.get(i + 1)[1] : text.length())
                    .replaceAll("\\*\\*.*?(\\*\\*|$)", "").strip();
            if (words.isBlank()) continue;
            if (days.put(marks.get(i)[0], words) != null) return List.of();
        }
        return days.entrySet().stream().map(e -> new Normalised.Day(e.getKey(), e.getValue(), null)).toList();
    }

    private static String titleCase(String shouted) {
        var out = new StringBuilder(shouted.toLowerCase());
        for (int i = 0; i < out.length(); i++) {
            if (Character.isLetter(out.charAt(i)) && (i == 0 || !Character.isLetter(out.charAt(i - 1)))) {
                out.setCharAt(i, Character.toUpperCase(out.charAt(i)));
            }
        }
        return out.toString();
    }
}

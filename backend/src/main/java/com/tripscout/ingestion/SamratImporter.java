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
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Samrat Travels: one programme page with many tours, no model involved. Operator rule (blueprint A9, product
 * owner): their "Fare" is per person on twin sharing. The season is printed only inside the leaflet pictures
 * (April 2026 to March 2027), so the importer stops if the site shows different pictures.
 */
@Service
public class SamratImporter {
    private static final Logger log = LoggerFactory.getLogger(SamratImporter.class);
    static final String BASE = "https://samrattravels.co.in";
    private static final String NAME = "Samrat Travels";
    private static final String PACKAGES = BASE + "/index.php/package-tour-2/";
    private static final int SEASON_YEAR = 2026;
    private static final List<String> LEAFLET = List.of("/uploads/2026/01/New-Project-692x1024.webp", "/uploads/2026/01/New-Project-2-692x1024.webp");
    private static final Pattern DATE_TOKEN = Pattern.compile("(?i)(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\\.?|(?<!\\d)(\\d{1,2})(?!\\d)");
    private static final List<String> MONTHS = List.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec");

    public record Summary(int listings, int unchanged, int processed, int vanished, int departures, List<String> skipped) {}

    private final ListingImporter listings;
    private final ObjectMapper json;
    private final Clock clock;

    SamratImporter(ListingImporter listings, ObjectMapper json, Clock clock) {
        this.listings = listings;
        this.json = json;
        this.clock = clock;
    }

    public Summary run(WebPages web) throws IOException, InterruptedException {
        return run(web.get(PACKAGES), web.get(BASE + "/index.php/terms-and-conditions/"), web.get(BASE + "/index.php/our-leaflet/"));
    }

    public Summary run(String packages, String terms, String leaflet) throws IOException {
        for (String picture : LEAFLET) {
            if (!leaflet.contains(picture)) throw new IOException("The leaflet changed, so the season of the dates is no longer known");
        }
        String rules = squash(Jsoup.parse(terms).text());
        String included = between(rules, "Fare Includes (Sightseeing.+?)\\s*Advance Amount");
        String excluded = between(rules, "Cost Excludes (Train fare.+?)\\s*Children Concession");
        String tax = rules.matches("(?is).*G\\.?S\\.?T\\.? charges[^.]*paid extra.*") || rules.matches("(?is).*G\\.S\\.T charges.*extra.*") ? "EXCLUDED" : "UNKNOWN";
        String travel = excluded != null ? "EXCLUDED" : "UNKNOWN";

        var found = new ArrayList<ListingImporter.Listing>();
        var skipped = new ArrayList<String>();
        var seen = new LinkedHashMap<String, Integer>();
        LocalDate today = LocalDate.now(clock);
        for (Element box : Jsoup.parse(packages).select(".elementor-image-box-content")) {
            Element title = box.selectFirst(".elementor-image-box-title");
            Element body = box.selectFirst(".elementor-image-box-description");
            if (title == null || body == null) continue;
            String heading = squash(title.text()).replaceFirst("\\s*:\\s*$", "");
            String text = squash(body.text().replace(' ', ' '));
            Matcher days = Pattern.compile("(?i)DAYS\\s*:\\s*(\\d{1,2})").matcher(text);
            Matcher fare = Pattern.compile("(?i)FARE\\s*:\\s*(?:Rs\\.?|₹)[\\s₹]*([\\d,]{4,})\\s*/-").matcher(text);
            int places = text.indexOf("Places Covered");
            if (!days.find() || places < 0) continue;
            String dateLine = text.substring(0, places).strip();
            int duration = Integer.parseInt(days.group(1));
            String name = titleCase(heading);

            var evidence = new ArrayList<Evidence>();
            evidence.add(new Evidence("operator.name", FieldClass.CRITICAL, NAME, "SITE_OWNER", 1, NAME, true, true));
            evidence.add(new Evidence("package.name", FieldClass.CRITICAL, name, "TOUR_HEADING", 1, heading, true, true));
            evidence.add(new Evidence("package.durationDays", FieldClass.CRITICAL, Integer.toString(duration), "STATED", 1, days.group(), true, true));
            var departures = new ArrayList<Normalised.Departure>();
            for (LocalDate date : dates(dateLine)) {
                var e = new Evidence("departures[" + date + "].date", FieldClass.CRITICAL, date.toString(), "SEASON_FROM_LEAFLET_PICTURE", 1, dateLine, true, true);
                evidence.add(e);
                if (!date.isBefore(today)) departures.add(new Normalised.Departure(date, e));
            }
            if (departures.isEmpty()) {
                skipped.add(name + " " + duration);
                continue;
            }
            var fares = new ArrayList<Normalised.Fare>();
            if (fare.find()) {
                long amount = Long.parseLong(fare.group(1).replace(",", "")) * 100;
                var e = new Evidence("fares[ADULT|DOUBLE].amount", FieldClass.CRITICAL, Long.toString(amount), "OPERATOR_RULE_A9", 1, fare.group(), true, true);
                evidence.add(e);
                fares.add(new Normalised.Fare("ADULT", "DOUBLE", null, null, null, amount, tax, travel, e, null, null));
            }
            var contacts = new ArrayList<Normalised.Contact>();
            contacts.add(new Normalised.Contact("PHONE", "9830280387"));
            contacts.add(new Normalised.Contact("PHONE", "8240742008"));
            contacts.removeIf(c -> !packages.contains(c.value()));
            contacts.add(new Normalised.Contact("WEBSITE", BASE));
            var data = new Normalised(NAME, name, duration, "STATED", departures, fares, List.of(), false,
                    included == null ? List.of() : List.of(included), excluded == null ? List.of() : List.of(excluded), contacts, evidence);

            // Two tours may share a heading; length tells them apart, and a counter if even that repeats.
            String key = heading.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "") + "-" + duration + "d";
            int n = seen.merge(key, 1, Integer::sum);
            String id = PACKAGES + "#" + key + (n > 1 ? "-" + n : "");
            found.add(new ListingImporter.Listing(id, PACKAGES, name, data, json.writeValueAsString(Map.of("url", id, "text", text, "terms", rules)),
                    packages.getBytes(StandardCharsets.UTF_8), "html"));
        }
        var result = listings.importAll(listings.operator("samrat-travels", NAME), BASE, "samrat-1", found);
        var summary = new Summary(result.listings(), result.unchanged(), result.processed(), result.vanished(), result.departures(), skipped);
        log.info("Samrat import finished: {}", summary);
        return summary;
    }

    /** "Apr. 25 | May 16, 23 | Feb. 20": April to December are 2026, January to March 2027. */
    static List<LocalDate> dates(String line) {
        var result = new ArrayList<LocalDate>();
        int month = 0;
        Matcher m = DATE_TOKEN.matcher(line);
        while (m.find()) {
            if (m.group(1) != null) {
                month = MONTHS.indexOf(m.group(1).toLowerCase()) + 1;
                continue;
            }
            if (month == 0) continue;
            try {
                LocalDate date = LocalDate.of(month >= 4 ? SEASON_YEAR : SEASON_YEAR + 1, month, Integer.parseInt(m.group(2)));
                if (!result.contains(date)) result.add(date);
            } catch (DateTimeException invalid) {
                log.warn("Unreadable date {} {} ignored", month, m.group(2));
            }
        }
        return result;
    }

    private static String between(String text, String pattern) {
        Matcher m = Pattern.compile(pattern).matcher(text);
        return m.find() ? m.group(1).strip() : null;
    }

    private static String titleCase(String shouted) {
        var out = new StringBuilder(shouted.toLowerCase());
        for (int i = 0; i < out.length(); i++) {
            if (Character.isLetter(out.charAt(i)) && (i == 0 || !Character.isLetter(out.charAt(i - 1)) && "'’".indexOf(out.charAt(i - 1)) < 0)) {
                out.setCharAt(i, Character.toUpperCase(out.charAt(i)));
            }
        }
        return out.toString();
    }
}

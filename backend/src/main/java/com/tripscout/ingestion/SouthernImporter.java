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
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Southern Travels' fixed-departure pages: a departure list, a price table by travel period and a day-wise plan.
 * No model involved.
 */
@Service
public class SouthernImporter {
    private static final Logger log = LoggerFactory.getLogger(SouthernImporter.class);
    static final String BASE = "https://www.southerntravelsindia.com";
    private static final String NAME = "Southern Travels";
    private static final Pattern LINK = Pattern.compile("(?i)Fixed-Departure-Itinerary-[^\"'<> ]+_\\d+");
    private static final List<String> MONTHS = List.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec");
    private static final Pattern PERIOD = Pattern.compile("([A-Za-z]{3})[a-z]*-(20\\d\\d)\\s*To\\s*([A-Za-z]{3})[a-z]*-(20\\d\\d)", Pattern.CASE_INSENSITIVE);

    public record Summary(int listings, int unchanged, int processed, int vanished, int departures, List<String> skipped) {}

    private final ListingImporter listings;
    private final ObjectMapper json;
    private final Clock clock;

    SouthernImporter(ListingImporter listings, ObjectMapper json, Clock clock) {
        this.listings = listings;
        this.json = json;
        this.clock = clock;
    }

    public Summary run(WebPages web) throws IOException, InterruptedException {
        var pages = new LinkedHashMap<String, String>();
        // The same link is written both with "&" and "&amp;": unescape first, so each page is read once.
        // International pages that use the fixed-departure layout are read too; their other layout isn't.
        Matcher m = LINK.matcher(Parser.unescapeEntities(web.get(BASE + "/India-Tour-Packages.aspx") + web.get(BASE + "/International-Tour-Packages.aspx"), false));
        while (m.find()) {
            String url = BASE + "/" + m.group();
            if (!pages.containsKey(url)) {
                try {
                    pages.put(url, web.get(url));
                } catch (IOException | IllegalArgumentException unreadable) {
                    log.warn("Southern Travels page skipped: {}", unreadable.getMessage());
                }
            }
        }
        return run(pages);
    }

    /** @param pages page address to its HTML */
    public Summary run(Map<String, String> pages) throws IOException {
        var found = new ArrayList<ListingImporter.Listing>();
        var skipped = new ArrayList<String>();
        for (var page : pages.entrySet()) {
            var data = read(page.getValue());
            if (data == null) {
                skipped.add(page.getKey().substring(page.getKey().lastIndexOf('-') + 1));
                continue;
            }
            // The page carries session fields that change on every visit, so only the tour itself is compared.
            var raw = Map.of("url", page.getKey(), "name", data.packageName(), "text",
                    data.departures().stream().map(x -> x.date().toString()).toList() + " " + data.fares().stream().map(f -> f.key() + "=" + f.amountMinor()).toList()
                            + " " + data.itinerary());
            found.add(new ListingImporter.Listing(page.getKey(), page.getKey(), data.packageName(), data, json.writeValueAsString(raw),
                    page.getValue().getBytes(StandardCharsets.UTF_8), "html"));
        }
        var result = listings.importAll(listings.operator("southern-travels", NAME), BASE, "southern-1", found);
        var summary = new Summary(result.listings(), result.unchanged(), result.processed(), result.vanished(), result.departures(), skipped);
        log.info("Southern Travels import finished: {}", summary);
        return summary;
    }

    private Normalised read(String html) {
        Document doc = Jsoup.parse(html);
        Element heading = doc.selectFirst("h1.title span");
        if (heading == null) return null;
        String title = squash(heading.text());
        Matcher length = Pattern.compile("(?i)(\\d{1,2})\\s*D\\s*/\\s*\\d{1,2}\\s*N").matcher(title);
        Integer days = length.find() ? Integer.valueOf(length.group(1)) : null;
        String base = title.replaceAll("(?i)\\s*[-–]?\\s*\\d{1,2}\\s*D\\s*/\\s*\\d{1,2}\\s*N.*$", "").replaceAll("(?i)\\s+Package\\b", "").strip();

        var itinerary = new ArrayList<Normalised.Day>();
        String from = startTown(value(doc, "hdnItiDayTitle_0"), value(doc, "hdnItiPlaceOfVisit_0"));
        for (int i = 0; i < 90; i++) {
            String number = value(doc, "hdnItinairyDayNo_" + i);
            if (number == null) break;
            String dayTitle = value(doc, "hdnItiDayTitle_" + i);
            String words = value(doc, "hdnItiPlaceOfVisit_" + i);
            String text = squash(Jsoup.parse((dayTitle == null ? "" : dayTitle + " · ") + (words == null ? "" : words)).text().replace(' ', ' ')).strip();
            if (number.matches("\\d{1,2}") && !text.isBlank()) {
                String halt = value(doc, "hdNightHalt_" + i);
                itinerary.add(new Normalised.Day(Integer.parseInt(number), text, halt == null || halt.isBlank() ? null : squash(halt)));
            }
        }
        if (base.equals(base.toUpperCase())) base = titleCase(base);
        String name = base + (from == null || base.matches("(?i).*\\bEx[ .-].*") ? "" : " (from " + from + ")");

        // Two tours can share a heading and differ only in how one travels; the page's title says which.
        Matcher by = Pattern.compile("(?i)\\bby (Helicopter|Volvo|Flight|Train)\\b").matcher(doc.title());
        if (by.find() && !name.toLowerCase().contains(by.group(1).toLowerCase())) name = name + " · by " + titleCase(by.group(1));

        var evidence = new ArrayList<Evidence>();
        evidence.add(new Evidence("operator.name", FieldClass.CRITICAL, NAME, "SITE_OWNER", 1, NAME, true, true));
        evidence.add(new Evidence("package.name", FieldClass.CRITICAL, name, "PAGE_HEADING", 1, title, true, true));
        evidence.add(new Evidence("package.durationDays", FieldClass.CRITICAL, days == null ? null : days.toString(), "STATED", 1, title, days != null, true));

        LocalDate today = LocalDate.now(clock);
        var dates = new TreeSet<LocalDate>();
        for (Element option : doc.select("select[id$=ddlJDate] option")) {
            Matcher m = Pattern.compile("(\\d\\d)/(\\d\\d)/(20\\d\\d)").matcher(option.attr("value"));
            if (!m.matches()) continue;
            try {
                LocalDate date = LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
                if (!date.isBefore(today)) dates.add(date);
            } catch (DateTimeException invalid) {
                log.warn("Unreadable date {} ignored", option.attr("value"));
            }
        }
        if (dates.isEmpty()) return null;
        var departures = new ArrayList<Normalised.Departure>();
        for (LocalDate date : dates) {
            var e = new Evidence("departures[" + date + "].date", FieldClass.CRITICAL, date.toString(), "DEPARTURE_LIST", 1, date.toString(), true, true);
            evidence.add(e);
            departures.add(new Normalised.Departure(date, e));
        }

        // The price table is held as escaped HTML inside the page.
        String unescaped = Parser.unescapeEntities(html, false);
        String tax = unescaped.matches("(?s).*GST\\s*@\\s*[\\d.]+\\s*%\\s*applicable.*") ? "EXCLUDED" : "UNKNOWN";
        var fares = fares(unescaped, new ArrayList<>(dates), tax, evidence);

        var inclusions = new ArrayList<String>();
        for (Element p : doc.select("p")) {
            String line = squash(p.text().replace('\u00a0', ' ')).strip();
            if (line.startsWith("Fare Includes:")) inclusions.add(line.substring("Fare Includes:".length()).strip());
        }

        var contacts = new ArrayList<Normalised.Contact>();
        doc.select("a[href^=tel:]").stream().map(a -> a.attr("href").substring(4).replaceAll("[^+0-9]", "")).filter(p -> p.length() >= 10).distinct()
                .limit(3).forEach(p -> contacts.add(new Normalised.Contact("PHONE", p)));
        contacts.add(new Normalised.Contact("WEBSITE", BASE));
        return new Normalised(NAME, name, days, "STATED", departures, fares, itinerary, days != null && itinerary.size() == days,
                inclusions, List.of(), contacts, evidence);
    }

    private static final String TOWNS = "(Delhi|Hyderabad|Ahmedabad|Chennai|Cochin|Bhubaneswar|Visakhapatnam|Guwahati|Gorakhpur|Port Blair|Hubli)";
    private static final List<String> START_PATTERNS = List.of("(Karol Bagh)", "from our " + TOWNS, "departure from " + TOWNS,
            "arriv\\w*(?: at| in)? " + TOWNS, "hotel in " + TOWNS, "^\\W*" + TOWNS + "\\b(?: local| ?[-–])");

    /** Where day 1 says the tour starts; null when it doesn't say plainly. */
    static String startTown(String dayTitle, String words) {
        String title = dayTitle == null ? "" : dayTitle.strip();
        String text = title + " " + (words == null ? "" : words);
        for (String pattern : START_PATTERNS) {
            Matcher m = Pattern.compile("(?i)" + pattern).matcher(pattern.startsWith("^") ? title : text);
            if (m.find()) return m.group(1).equalsIgnoreCase("Karol Bagh") ? "Delhi" : titleCase(m.group(1));
        }
        return null;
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

    /** One price column per travel period. Anything else (several room categories, say) gives no price. */
    static List<Normalised.Fare> fares(String html, List<LocalDate> dates, String tax, List<Evidence> evidence) {
        var fares = new ArrayList<Normalised.Fare>();
        int row = html.indexOf("Adult on Twin Sharing");
        if (row < 0) return fares;
        int start = html.lastIndexOf("<table", row);
        int end = html.indexOf("</table>", row);
        if (start < 0 || end < 0) return fares;
        Element table = Jsoup.parse(html.substring(start, end + 8)).selectFirst("table");
        var periods = new ArrayList<List<YearMonth[]>>();
        for (Element cell : table.select("tr").first().select("th, td")) {
            var ranges = new ArrayList<YearMonth[]>();
            Matcher m = PERIOD.matcher(cell.text().replace(' ', ' '));
            while (m.find()) {
                int a = MONTHS.indexOf(m.group(1).toLowerCase()) + 1;
                int b = MONTHS.indexOf(m.group(3).toLowerCase()) + 1;
                if (a > 0 && b > 0) ranges.add(new YearMonth[] {YearMonth.of(Integer.parseInt(m.group(2)), a), YearMonth.of(Integer.parseInt(m.group(4)), b)});
            }
            if (!ranges.isEmpty()) periods.add(ranges);
        }
        for (Element tr : table.select("tr")) {
            var cells = tr.select("td");
            if (cells.size() != periods.size() + 1) continue;
            String label = squash(cells.get(0).text().replace(' ', ' ')).strip();
            String passenger = "ADULT";
            String occupancy;
            Integer min = null;
            Integer max = null;
            if (label.equalsIgnoreCase("Adult on Twin Sharing")) occupancy = "DOUBLE";
            else if (label.equalsIgnoreCase("Adult on Triple Sharing")) occupancy = "TRIPLE";
            else if (label.equalsIgnoreCase("Single Adult In a Room")) occupancy = "SINGLE";
            else if (label.matches("(?i)Child\\s*\\(5-11\\)\\s*Without Bed")) {
                passenger = "CHILD";
                occupancy = "UNKNOWN";
                min = 5;
                max = 11;
            } else continue;
            for (LocalDate date : dates) {
                YearMonth month = YearMonth.from(date);
                for (int column = 0; column < periods.size(); column++) {
                    if (periods.get(column).stream().noneMatch(r -> !month.isBefore(r[0]) && !month.isAfter(r[1]))) continue;
                    // The first figure is the price; a struck-through figure in brackets follows it.
                    Matcher amount = Pattern.compile("^\\D*([\\d,]{4,})").matcher(squash(cells.get(column + 1).text().replace(' ', ' ')));
                    if (!amount.find()) break;
                    long paise = Long.parseLong(amount.group(1).replace(",", "")) * 100;
                    var e = new Evidence("fares[" + passenger + "|" + occupancy + "|" + date + "].amount", FieldClass.CRITICAL, Long.toString(paise),
                            "PRICE_TABLE_PERIOD", 1, label + " " + amount.group(1), true, true);
                    evidence.add(e);
                    fares.add(new Normalised.Fare(passenger, occupancy, min, max, null, paise, tax, "UNKNOWN", e, date, null));
                    break;
                }
            }
        }
        return fares;
    }

    private static String value(Document doc, String idEnd) {
        Element input = doc.selectFirst("input[id$=" + idEnd + "]");
        return input == null ? null : input.attr("value");
    }
}

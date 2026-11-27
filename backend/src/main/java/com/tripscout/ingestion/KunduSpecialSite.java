package com.tripscout.ingestion;

import static com.tripscout.shared.Texts.squash;

import java.time.LocalDate;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/** Reads the structure of kunduspecial.co.in. Pure: HTML in, stated facts out. No model involved. */
final class KunduSpecialSite {
    static final String BASE = "https://kunduspecial.co.in";

    record Day(int day, String station, String text) {}

    /** @param quote the block's own wording for name, date, length and fare */
    record Departure(LocalDate date, String title, String route, Integer days, Long fareInr, long sightseeingInr,
                     List<Day> itinerary, String quote) {}

    record TourPage(String heading, List<Departure> departures) {}

    record ScheduleRow(LocalDate date, int days, long fareInr) {}

    /** Sentences of the rules page that fares depend on; null when the page no longer says so. */
    record Rules(String twinSharing, String perPerson, String gst, String entryFees, List<String> childCharges, List<String> phones) {
        boolean supportsPerPersonTwinSharing() {
            return twinSharing != null && perPerson != null;
        }
    }

    private static final Pattern MONEY = Pattern.compile("([\\d,]+)(?:\\.\\d\\d)?");

    private KunduSpecialSite() {}

    static Set<String> tourLinks(String toursHtml) {
        var links = new LinkedHashSet<String>();
        for (Element a : Jsoup.parse(toursHtml).select("a[href]")) {
            String href = a.attr("href");
            if (href.matches(Pattern.quote(BASE) + "/tour/[a-z0-9-]+/")) links.add(href);
        }
        return links;
    }

    static TourPage tourPage(String html) {
        var doc = Jsoup.parse(html);
        var headings = doc.select("h1, h2");
        var departures = new ArrayList<Departure>();
        String heading = null;
        for (Element h : headings) {
            String text = squash(h.text());
            if (!text.isEmpty() && !text.contains("experience") && !text.startsWith("Founder")) {
                heading = text;
                break;
            }
        }
        for (Element group : doc.select(".date-group-holder[id]")) {
            if (!group.id().matches("20\\d{6}")) continue;
            LocalDate date = LocalDate.parse(group.id(), DateTimeFormatter.BASIC_ISO_DATE);
            for (Element holder : group.select(".package-holder")) {
                Element info = holder.selectFirst(".package-info");
                if (info == null || info.selectFirst("h5") == null) continue;
                String title = squash(info.selectFirst("h5").text());
                String route = info.selectFirst(".package-desc") == null ? "" : squash(info.selectFirst(".package-desc").text());
                Integer days = null;
                Long fare = null;
                long sightseeing = 0;
                var quote = new StringBuilder(title);
                for (Element item : info.select(".detail-item")) {
                    String text = squash(item.text());
                    quote.append(" | ").append(text);
                    Matcher m = MONEY.matcher(text);
                    if (!m.find()) continue;
                    long value = Long.parseLong(m.group(1).replace(",", ""));
                    if (text.startsWith("Duration")) days = (int) value;
                    else if (text.startsWith("Fare") && value > 0) fare = value;
                    else if (text.startsWith("S/Seeing")) sightseeing = value;
                }
                var itinerary = new ArrayList<Day>();
                for (Element row : holder.select(".package-itinerary .row:not(.header)")) {
                    var cells = row.select("> .cell");
                    if (cells.size() == 3 && cells.get(0).text().strip().matches("\\d{1,2}")) {
                        itinerary.add(new Day(Integer.parseInt(cells.get(0).text().strip()), squash(cells.get(1).text()),
                                squash(cells.get(2).text())));
                    }
                }
                departures.add(new Departure(date, title, route, days, fare, sightseeing, itinerary, quote.toString()));
            }
        }
        return new TourPage(heading, departures);
    }

    static List<ScheduleRow> schedule(String html) {
        String text = squash(Jsoup.parse(html).text());
        Pattern row = Pattern.compile("(January|February|March|April|May|June|July|August|September|October|November|December)-(20\\d\\d)-(\\d\\d)"
                + ".*?Days: ?(\\d+).*?Fare: ?([\\d,]+)\\.\\d\\d");
        return row.matcher(text).results().map(m -> new ScheduleRow(
                LocalDate.of(Integer.parseInt(m.group(2)), Month.valueOf(m.group(1).toUpperCase(Locale.ROOT)), Integer.parseInt(m.group(3))),
                Integer.parseInt(m.group(4)), Long.parseLong(m.group(5).replace(",", "")))).toList();
    }

    static Rules rules(String html) {
        var doc = Jsoup.parse(html);
        var lines = new ArrayList<String>();
        for (Element e : doc.select("p, li, h3, h4, h5, h6")) lines.add(squash(e.text()));
        List<String> children = lines.stream().filter(l -> l.matches("(?i)^(between|less than|upto|up to)\\b.*(years|days tour).*")).toList();
        var phones = new LinkedHashSet<String>();
        Matcher ph = Pattern.compile("Ph:\\s*([0-9 ,]+)").matcher(squash(doc.text()));
        if (ph.find()) {
            for (String p : ph.group(1).split(",")) if (p.replaceAll("\\D", "").length() >= 8) phones.add(p.strip());
        }
        return new Rules(find(lines, "all the rooms are twin sharing"), find(lines, "booking amount per person"),
                find(lines, "gst @"), find(lines, "does not include any entry fees"), children, List.copyOf(phones));
    }

    private static String find(List<String> lines, String phrase) {
        return lines.stream().filter(l -> l.toLowerCase(Locale.ROOT).contains(phrase)).findFirst().orElse(null);
    }
}

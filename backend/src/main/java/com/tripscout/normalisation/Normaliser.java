package com.tripscout.normalisation;

import com.tripscout.shared.Texts;
import static com.tripscout.shared.Texts.squash;

import com.tripscout.extraction.RawExtraction;
import com.tripscout.normalisation.Normalised.Evidence;
import com.tripscout.normalisation.Normalised.FieldClass;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure, deterministic. The model only reports what it read; every rule (years, duration, adult fares,
 * age bands, occupancy, tax, transport) is applied here from the document's own text.
 */
public final class Normaliser {
    private static final Pattern DATE = Pattern.compile("\\s*(\\d{1,2})[-./](\\d{1,2})(?:[-./](20\\d\\d))?\\s*");
    private static final Pattern DAY_MONTH = Pattern.compile("(?<!\\d)\\d{1,2}[-.]\\d{1,2}(?!\\d)");
    private static final Pattern WRITTEN_DATE = Pattern.compile("(?<!\\d)\\d{1,2}[-./](\\d{1,2})[-./](20\\d\\d)(?!\\d)");
    private static final Pattern SEASON = Pattern.compile("(20\\d\\d)\\s*-\\s*(?:20)?(\\d\\d)\\b");
    private static final Pattern AGE_RANGE = Pattern.compile("(?i)\\b0?(\\d{1,2})\\s*-\\s*(\\d{1,2})\\s*(?:yrs|years)");
    private static final Pattern AGE_BELOW = Pattern.compile("(?i)below\\s*0?(\\d{1,2})\\s*(?:yrs|years)");
    private static final Pattern CHILD = Pattern.compile("(?i)child|kid|yrs|years");
    private static final Pattern INFANT = Pattern.compile("(?i)infant");
    private static final Pattern PER_PERSON = Pattern.compile("(?i)per\\s*(person|head)");
    private static final Pattern MONEY = Pattern.compile("(?i)\\brs(?![a-z])|₹|\\binr\\b");

    private final List<String> pages;
    private String documentName;
    private String tourName;
    private boolean seasonFromFileName;
    private final List<Evidence> evidence = new ArrayList<>();

    private Normaliser(List<String> pages) {
        this.pages = pages;
    }

    public static Normalised normalise(RawExtraction raw, List<String> pages) {
        return normalise(raw, pages, null);
    }

    /** @param documentName file name; its "2026-27" is season evidence when the text states none (blueprint §5) */
    public static Normalised normalise(RawExtraction raw, List<String> pages, String documentName) {
        var normaliser = new Normaliser(pages);
        normaliser.documentName = documentName;
        return normaliser.run(raw);
    }

    private Normalised run(RawExtraction raw) {
        String operator = core("operator.name", raw.operatorName());
        String title = core("package.name", raw.packageTitle());
        String name = title == null ? null
                : squash(title.replaceAll("(?i)\\bitinerary\\b", "").replaceAll(SEASON.pattern(), ""));
        tourName = name;
        Integer seasonStart = seasonStart(raw);

        var departures = new ArrayList<Normalised.Departure>();
        for (var d : orEmpty(raw.departures())) {
            var departure = departure(d, seasonStart);
            if (departure != null) departures.add(departure);
        }
        var fares = new ArrayList<Normalised.Fare>();
        for (var f : orEmpty(raw.fares())) fares.add(fare(f, raw.pricingBasisHeading()));

        var days = new ArrayList<Normalised.Day>();
        for (var d : orEmpty(raw.itinerary())) {
            // A day is kept only if its programme is really in the page text (letters and digits compared).
            if (d.program() != null && onPage(d.page()) && alnum(page(d.page())).contains(alnum(d.program()))) {
                days.add(new Normalised.Day(d.day(), squash(d.program()), d.nightStay()));
            }
        }
        boolean itineraryComplete = !days.isEmpty() && days.size() == orEmpty(raw.itinerary()).size();

        var duration = duration(raw);
        var contacts = new ArrayList<Normalised.Contact>();
        for (String phone : orEmpty(raw.phones())) if (present(phone)) contacts.add(new Normalised.Contact("PHONE", squash(phone)));
        if (raw.email() != null && present(raw.email())) contacts.add(new Normalised.Contact("EMAIL", raw.email().strip()));
        if (raw.website() != null && present(raw.website())) contacts.add(new Normalised.Contact("WEBSITE", raw.website().strip()));

        return new Normalised(operator, name, duration == null ? null : duration.days(),
                duration == null ? null : duration.note(), departures, fares, days, itineraryComplete,
                orEmpty(raw.inclusions()).stream().filter(this::presentLoosely).toList(),
                orEmpty(raw.exclusions()).stream().filter(this::presentLoosely).toList(), contacts, evidence);
    }

    private String core(String path, RawExtraction.Fact fact) {
        if (fact == null || fact.value() == null || fact.page() == null) return null;
        boolean verified = quoted(fact.quote(), fact.page()) && alnum(fact.quote()).contains(alnum(fact.value()));
        record(new Evidence(path, FieldClass.CRITICAL, squash(fact.value()), null, fact.page(), fact.quote(), verified, verified));
        return verified ? squash(fact.value()) : null;
    }

    /** First year of a "2026-27" season, only if that season text is really in the document. */
    private Integer seasonStart(RawExtraction raw) {
        for (var fact : new RawExtraction.Fact[] {raw.season(), raw.packageTitle()}) {
            if (fact == null || fact.value() == null) continue;
            Matcher m = SEASON.matcher(fact.value());
            if (m.find() && pages.stream().anyMatch(p -> squash(p).contains(squash(m.group())))) {
                int start = Integer.parseInt(m.group(1));
                if (Integer.parseInt(m.group(2)) == (start + 1) % 100) return start;
            }
        }
        if (documentName != null) {
            Matcher m = SEASON.matcher(documentName);
            if (m.find() && Integer.parseInt(m.group(2)) == (Integer.parseInt(m.group(1)) + 1) % 100) {
                seasonFromFileName = true;
                return Integer.parseInt(m.group(1));
            }
        }
        return null;
    }

    private Normalised.Departure departure(RawExtraction.Departure d, Integer seasonStart) {
        Matcher m = DATE.matcher(d.raw());
        boolean verified = quoted(d.quote(), d.page()) && d.quote().contains(d.raw().strip());
        // Amendment A4: a line naming the tour and listing several dates is a departure list too.
        boolean bound = onPage(d.page())
                && (page(d.page()).toLowerCase().contains("departure") || titleLineWithDates(d.quote()));
        LocalDate date = null;
        String note = null;
        if (m.matches()) {
            int day = Integer.parseInt(m.group(1));
            int month = Integer.parseInt(m.group(2));
            Integer year = m.group(3) == null ? null : Integer.valueOf(m.group(3));
            // Amendment A7: a year written earlier in the same list carries forward ("22-03-2027, 05-04" is April 2027).
            Integer carried = year == null ? carriedYear(d, month) : null;
            if (carried != null) {
                year = carried;
                note = "YEAR_CARRIED_FORWARD";
            } else if (year == null && seasonStart != null) {
                year = month >= 4 ? seasonStart : seasonStart + 1; // April-December, then January-March
                note = seasonFromFileName ? "YEAR_FROM_SEASON_IN_FILE_NAME" : "YEAR_FROM_SEASON";
            }
            try {
                if (year != null) date = LocalDate.of(year, month, day);
            } catch (DateTimeException invalid) {
                note = "INVALID_DATE";
            }
            // An explicit year outside the stated season is a contradiction, not something to correct.
            if (date != null && seasonStart != null
                    && (date.isBefore(LocalDate.of(seasonStart, 4, 1)) || date.isAfter(LocalDate.of(seasonStart + 1, 12, 31)))) {
                date = null;
                note = "OUTSIDE_SEASON";
            }
        }
        var ev = new Evidence("departures[" + (date == null ? d.raw().strip() : date) + "].date", FieldClass.CRITICAL,
                date == null ? null : date.toString(), note, d.page(), d.quote(), verified && date != null, bound);
        record(ev);
        return date == null || !verified ? null : new Normalised.Departure(date, ev);
    }

    private Normalised.Fare fare(RawExtraction.Fare f, RawExtraction.Fact heading) {
        String quote = f.quote() == null ? "" : squash(f.quote());
        // The quote must hold this amount and exactly one price, so it cannot belong to a neighbouring fare.
        boolean verified = quoted(f.quote(), f.page())
                && Pattern.compile("(?<!\\d)" + f.amountInr() + "(?!\\d)").matcher(quote.replace(",", "")).find()
                && MONEY.matcher(quote).results().count() == 1;

        boolean infant = INFANT.matcher(quote).find();
        boolean child = !infant && CHILD.matcher(quote).find();
        String occupancy = occupancy(quote);
        boolean perPerson = heading != null && heading.page() != null && heading.page() == f.page()
                && quoted(heading.quote(), heading.page()) && PER_PERSON.matcher(heading.quote()).find()
                && squash(page(f.page())).indexOf(squash(heading.quote())) < squash(page(f.page())).indexOf(quote);

        String passenger = infant ? "INFANT" : child ? "CHILD" : "OTHER";
        String note = null;
        // Amendment A3: in a PER PERSON list, a room-occupancy fare is adult unless its line says otherwise.
        if (!infant && !child && perPerson && List.of("SINGLE", "DOUBLE", "TRIPLE").contains(occupancy)) {
            passenger = "ADULT";
            note = "ADULT_BY_PER_PERSON_OCCUPANCY";
        }
        Integer min = null;
        Integer max = null;
        Matcher range = AGE_RANGE.matcher(quote);
        Matcher below = AGE_BELOW.matcher(quote);
        if (range.find()) {
            min = Integer.valueOf(range.group(1));
            max = Integer.valueOf(range.group(2));
        } else if (below.find()) {
            max = Integer.parseInt(below.group(1)) - 1;
        }
        String seat = quote.toLowerCase().contains("bus seat") ? "BUS_SEAT" : null;
        // The model's own reading must agree with ours; disagreement means the binding is not established.
        boolean bound = perPerson && !passenger.equals("OTHER")
                && (f.occupancy().equals(occupancy) || occupancy.equals("UNKNOWN"));
        var ev = new Evidence("fares[" + passenger + "|" + occupancy + "|" + min + "-" + max + "].amount",
                FieldClass.CRITICAL, Long.toString(f.amountInr() * 100), note, f.page(), f.quote(), verified, bound);
        record(ev);
        return new Normalised.Fare(passenger, occupancy, min, max, seat, f.amountInr() * 100,
                taxStatus(f.page()), transportStatus(quote), ev, null, null);
    }

    /** The year of the last date written with one before this date in its quoted list, if any. */
    private static Integer carriedYear(RawExtraction.Departure d, int month) {
        if (d.quote() == null) return null;
        var mine = Pattern.compile("(?<![\\d./-])" + Pattern.quote(d.raw().strip()) + "(?![\\d]|[-./]\\d)").matcher(d.quote());
        if (!mine.find()) return null;
        var earlier = WRITTEN_DATE.matcher(d.quote().substring(0, mine.start())).results().toList();
        if (earlier.isEmpty()) return null;
        var last = earlier.getLast();
        int year = Integer.parseInt(last.group(2));
        return month < Integer.parseInt(last.group(1)) ? year + 1 : year;
    }

    private boolean titleLineWithDates(String quote) {
        return tourName != null && quote != null && Texts.normalise(quote).startsWith(Texts.normalise(tourName))
                && DAY_MONTH.matcher(quote).results().count() >= 2;
    }

    private static String occupancy(String quote) {
        String q = quote.toLowerCase();
        if (q.contains("single occupancy")) return "SINGLE";
        if (q.contains("double occupancy") || q.contains("twin sharing")) return "DOUBLE";
        if (q.contains("triple occupancy")) return "TRIPLE";
        if (q.contains("sharing basis")) return "SHARING";
        return "UNKNOWN";
    }

    private String taxStatus(int page) {
        String text = onPage(page) ? squash(page(page)).toLowerCase() : "";
        if (text.contains("gst applicable") || text.contains("gst extra")) return "EXCLUDED";
        if (text.contains("including gst") || text.contains("gst included")) return "INCLUDED";
        return "UNKNOWN";
    }

    private static String transportStatus(String quote) {
        String q = quote.toLowerCase().replace(" ", "");
        if (q.matches(".*(\\+|excluding)(train|rail|air).*")) return "EXCLUDED";
        if (q.matches(".*including(train|rail|air).*")) return "INCLUDED";
        return "UNKNOWN";
    }

    private record Duration(int days, String note) {}

    /** Amendment A1: stated length, otherwise a complete day table numbered 1..N. Nights are never computed. */
    private Duration duration(RawExtraction raw) {
        if (raw.statedDays() != null) {
            Pattern stated = Pattern.compile("(?i)(?<!\\d)0?" + raw.statedDays() + "\\s*days?\\b");
            for (int p = 1; p <= pages.size(); p++) {
                Matcher m = stated.matcher(page(p));
                if (m.find()) {
                    record(new Evidence("package.durationDays", FieldClass.CRITICAL, raw.statedDays().toString(), "STATED",
                            p, m.group(), true, true));
                    return new Duration(raw.statedDays(), "STATED");
                }
            }
            return null;
        }
        var rows = orEmpty(raw.itinerary()).stream().map(RawExtraction.Day::day).toList();
        if (rows.isEmpty()) return null;
        int n = rows.size();
        for (int i = 0; i < n; i++) if (rows.get(i) != i + 1) return null;
        // Confirm the numbering from the text itself: rows 1..N exist and there is no row N+1.
        String all = String.join("\n", pages);
        for (int day = 1; day <= n; day++) if (!hasDayRow(all, day)) return null;
        if (hasDayRow(all, n + 1)) return null;
        var table = orEmpty(raw.itinerary()).getFirst();
        record(new Evidence("package.durationDays", FieldClass.CRITICAL, Integer.toString(n), "FROM_ITINERARY_DAY_TABLE",
                table.page(), "day rows 1.." + n, true, true));
        return new Duration(n, "FROM_ITINERARY_DAY_TABLE");
    }

    private static boolean hasDayRow(String text, int day) {
        return Pattern.compile("(?m)^\\s*0?" + day + "(\\s|$)").matcher(text).find();
    }

    private void record(Evidence e) {
        evidence.add(e);
    }

    private boolean onPage(int page) {
        return page >= 1 && page <= pages.size();
    }

    private String page(int page) {
        return pages.get(page - 1);
    }

    private boolean quoted(String quote, int page) {
        return quote != null && !quote.isBlank() && onPage(page) && squash(page(page)).contains(squash(quote));
    }

    private boolean present(String value) {
        return value != null && !value.isBlank() && pages.stream().anyMatch(p -> squash(p).contains(squash(value)));
    }

    private boolean presentLoosely(String value) {
        String needle = alnum(value);
        return !needle.isEmpty() && pages.stream().anyMatch(p -> alnum(p).contains(needle));
    }

    private static String alnum(String s) {
        return s == null ? "" : s.toLowerCase().replaceAll("[^\\p{L}\\p{M}\\p{N}]", "");
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}

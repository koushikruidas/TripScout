package com.tripscout.ingestion;

import static com.tripscout.shared.Texts.squash;

import java.io.IOException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * Reads Discover India Tourism's "Tour Program" PDF, which holds many tours. Text is read in page position,
 * so each numbered heading is followed by its own details (reading order alone would mix tours up).
 */
final class DiscoverIndiaProgramme {
    record Date(String raw, LocalDate date, String note) {}

    record Fare(String passengerType, String occupancy, Integer ageMin, Integer ageMax, long amountInr, String line) {}

    /** @param problem why this block cannot be trusted, or null */
    record Tour(int page, String heading, String name, Integer days, Integer nights, List<Date> dates, List<Fare> fares,
                boolean gstExtra, boolean airExtra, String nightStays, String block, String problem) {}

    record Programme(List<Tour> tours, String trainExcluded, String includes, String excludes, List<String> phones, String email,
                     Integer seasonStart) {}

    private static final Pattern HEADING = Pattern.compile("(?<![\\d.])([0-3]\\d)\\. (?=[A-Z])");
    private static final Pattern DATE = Pattern.compile("(?<![\\d/])(\\d{1,2})/(\\d{1,2})(?:/(20\\d\\d))?(?![\\d/])");
    private static final Pattern ADULT = Pattern.compile("ADULT \\(per Head\\) \\((\\d) Heads in a DBR\\): ?₹ ?([\\d,]+)");
    private static final Pattern CHILD = Pattern.compile("\\*?(?:Child|Kids) \\(([^)]*)\\): ?₹ ?([\\d,]+)");

    private DiscoverIndiaProgramme() {}

    static Programme read(byte[] pdf) throws IOException {
        var pages = new ArrayList<String>();
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            if (doc.getNumberOfPages() > 40) throw new IOException("Unexpectedly long programme");
            var stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            for (int p = 1; p <= doc.getNumberOfPages(); p++) {
                stripper.setStartPage(p);
                stripper.setEndPage(p);
                pages.add(stripper.getText(doc));
            }
        }
        return parse(pages);
    }

    static Programme parse(List<String> pages) {
        String all = String.join("\n", pages);
        Matcher season = Pattern.compile("(20\\d\\d)\\s*[-–]\\s*(\\d\\d)\\b").matcher(all);
        Integer seasonStart = season.find() ? Integer.valueOf(season.group(1)) : null;

        var tours = new ArrayList<Tour>();
        for (int p = 0; p < pages.size(); p++) {
            String text = pages.get(p);
            int foreign = text.indexOf("FOREIGN TOURS");
            if (foreign >= 0) text = text.substring(0, foreign);
            var starts = HEADING.matcher(text).results().map(m -> m.start()).toList();
            for (int i = 0; i < starts.size(); i++) {
                String block = text.substring(starts.get(i), i + 1 < starts.size() ? starts.get(i + 1) : text.length());
                if (block.contains("Journey")) tours.add(tour(p + 1, block, seasonStart));
            }
        }
        String flat = squash(all);
        var phones = Pattern.compile("(?<!\\d)[6-9]\\d{9}(?!\\d)").matcher(flat).results().map(m -> m.group()).distinct().toList();
        Matcher email = Pattern.compile("[\\w.]+@[\\w.]+\\.[a-z]{2,}").matcher(flat);
        return new Programme(tours, sentence(flat, "Train Ticket and food borne by the Party", "Entire Tour"),
                between(flat, "TOUR PRICE INCLUDES:", "2. TOUR PRICE EXCLUDES:"), between(flat, "TOUR PRICE EXCLUDES:", "3. All Tour"),
                phones, email.find() ? email.group() : null, seasonStart);
    }

    private static Tour tour(int page, String block, Integer seasonStart) {
        String heading = squash(block.substring(0, block.indexOf('\n') < 0 ? block.length() : block.indexOf('\n')))
                .replaceFirst("^\\d\\d\\. ", "");
        Matcher days = Pattern.compile("(?i)(\\d+)\\s*DAYS").matcher(heading);
        Integer length = days.find() ? Integer.valueOf(days.group(1)) : null;
        // "5/6 DAYS" or two different lengths: the heading does not say which one this price is for.
        if (heading.matches("(?i).*\\d\\s*/\\s*\\d+\\s*DAYS.*") || days.find()) length = null;
        Matcher nights = Pattern.compile("(?i)(\\d+)\\s*NIGHT").matcher(heading);
        Integer stated = nights.find() ? Integer.valueOf(nights.group(1)) : null;

        var lines = block.lines().map(l -> squash(l)).toList();
        var fares = new ArrayList<Fare>();
        for (String line : lines) {
            Matcher a = ADULT.matcher(line);
            if (a.find()) {
                String occupancy = a.group(1).equals("2") ? "DOUBLE" : a.group(1).equals("3") ? "TRIPLE" : null;
                if (occupancy != null) fares.add(new Fare("ADULT", occupancy, null, null, money(a.group(2)), line));
                continue;
            }
            Matcher c = CHILD.matcher(line);
            if (c.find()) {
                Integer[] ages = ages(c.group(1));
                fares.add(new Fare("CHILD", "UNKNOWN", ages[0], ages[1], money(c.group(2)), line));
            }
        }

        String flat = squash(block);
        List<Date> dates = List.of();
        String problem = null;
        long dateLists = Pattern.compile("Date of Journey").matcher(flat).results().count();
        if (dateLists != 1) {
            problem = "NOT_A_SINGLE_DATE_LIST"; // none ("Everyday departure") or two tours run together
        } else {
            String list = flat.substring(flat.indexOf("Date of Journey"));
            int end = list.length();
            for (String next : new String[] {"Night Stay", "TOUR PRICE", "Tour Price"}) {
                int at = list.indexOf(next);
                if (at > 0) end = Math.min(end, at);
            }
            dates = dates(list.substring(0, end), seasonStart);
            if (fares.stream().filter(f -> f.occupancy().equals("DOUBLE")).count() > 1) problem = "TWO_TWIN_SHARING_PRICES";
        }
        int stay = flat.indexOf("Night Stay:");
        int price = flat.indexOf("Tour Price");
        String nightStays = stay >= 0 && price > stay ? flat.substring(stay + "Night Stay:".length(), price).strip() : null;
        return new Tour(page, heading, name(heading), length, stated, dates, fares, flat.matches(".*\\+ ?5% ?GST.*"),
                flat.toLowerCase(Locale.ROOT).matches(".*(air fare[^.]{0,60}(extra|own cost)|excluding air fare).*"),
                nightStays, flat, problem);
    }

    /**
     * Amendment A6: these lists are in date order, and a year written once applies to the dates after it
     * ("16/03/2027, 26/03, 05/04" are all 2027). A date that breaks the order is not trusted; when a written year
     * breaks it, the earlier dates it contradicts are not trusted either.
     */
    static List<Date> dates(String list, Integer seasonStart) {
        var result = new ArrayList<Date>();
        Integer year = null;
        LocalDate previous = null;
        for (var m : DATE.matcher(list).results().toList()) {
            boolean written = m.group(3) != null;
            if (written) year = Integer.valueOf(m.group(3));
            LocalDate date = null;
            String note = written ? null : "YEAR_CARRIED_FORWARD";
            try {
                if (year != null) date = LocalDate.of(year, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
            } catch (DateTimeException invalid) {
                note = "INVALID_DATE";
            }
            if (date != null && seasonStart != null
                    && (date.isBefore(LocalDate.of(seasonStart, 4, 1)) || date.isAfter(LocalDate.of(seasonStart + 1, 12, 31)))) {
                date = null;
                note = "OUTSIDE_SEASON";
            }
            if (date != null && previous != null && !date.isAfter(previous)) {
                if (written) {
                    LocalDate floor = date;
                    result.replaceAll(d -> d.date() != null && !d.date().isBefore(floor) ? new Date(d.raw(), null, "LIST_OUT_OF_ORDER") : d);
                } else {
                    date = null;
                    note = "LIST_OUT_OF_ORDER";
                }
            }
            if (date != null) previous = date;
            result.add(new Date(m.group(), date, note));
        }
        return result;
    }

    private static Integer[] ages(String text) {
        var numbers = Pattern.compile("\\d+").matcher(text).results().map(m -> Integer.valueOf(m.group())).toList();
        String t = text.toLowerCase(Locale.ROOT);
        if (t.startsWith("below") && numbers.size() == 2) return new Integer[] {numbers.get(1), numbers.get(0) - 1}; // "Below 5 to 2"
        if (t.startsWith("below") && numbers.size() == 1) return new Integer[] {null, numbers.getFirst() - 1};
        return numbers.size() == 2 ? new Integer[] {numbers.get(0), numbers.get(1)} : new Integer[] {null, null};
    }

    /** "04. VARANASI – AYODHYA (A.C. Transport) – (7 DAYS)" -> "Varanasi – Ayodhya". */
    private static String name(String heading) {
        String bare = heading.replaceAll("(?i)\\((?:[^()]*(?:DAYS|NIGHT|Transport|A\\.C|ROOM)[^()]*)\\)?", " ")
                .replaceAll("(?i)[-–]\\s*(A\\.C\\. Transport|\\d[\\d /]*DAYS.*)", " ").replaceAll("[\\s–/-]+$", "");
        var out = new StringBuilder();
        for (String word : squash(bare).replaceAll("[\\s–/-]+$", "").split(" ")) {
            String plain = word.replaceAll("[^A-Za-z]", "");
            if (plain.length() > 1 && plain.equals(plain.toUpperCase(Locale.ROOT))) {
                int first = word.indexOf(plain.charAt(0));
                word = word.substring(0, first + 1) + word.substring(first + 1).toLowerCase(Locale.ROOT);
            }
            out.append(out.isEmpty() ? "" : " ").append(word);
        }
        return out.toString();
    }

    private static long money(String text) {
        return Long.parseLong(text.replace(",", ""));
    }

    private static String sentence(String text, String phrase, String startsWith) {
        int at = text.indexOf(phrase);
        int start = at < 0 ? -1 : text.lastIndexOf(startsWith, at);
        return start < 0 ? null : text.substring(start, at + phrase.length());
    }

    private static String between(String text, String from, String to) {
        int a = text.indexOf(from);
        int b = a < 0 ? -1 : text.indexOf(to, a + from.length());
        return b < 0 ? null : text.substring(a + from.length(), b).strip();
    }
}

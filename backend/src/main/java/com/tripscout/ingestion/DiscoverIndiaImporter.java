package com.tripscout.ingestion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tripscout.normalisation.Normalised;
import com.tripscout.normalisation.Normalised.Evidence;
import com.tripscout.normalisation.Normalised.FieldClass;
import com.tripscout.shared.Texts;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Turns each fixed-departure tour of the programme PDF into a listing. No model involved. */
@Service
public class DiscoverIndiaImporter {
    private static final Logger log = LoggerFactory.getLogger(DiscoverIndiaImporter.class);
    static final String BASE = "https://discoverindiatourism.co.in";
    static final String PROGRAMME = BASE + "/download/tour-program-2026-27.pdf";

    public record Summary(int listings, int unchanged, int processed, int vanished, int departures, List<String> skipped) {}

    private final ListingImporter listings;
    private final ObjectMapper json;

    DiscoverIndiaImporter(ListingImporter listings, ObjectMapper json) {
        this.listings = listings;
        this.json = json;
    }

    public Summary run(WebPages web) throws IOException, InterruptedException {
        return run(web.bytes(PROGRAMME));
    }

    public Summary run(byte[] pdf) throws IOException {
        var programme = DiscoverIndiaProgramme.read(pdf);
        var found = new ArrayList<ListingImporter.Listing>();
        var skipped = new ArrayList<String>();
        for (var tour : programme.tours()) {
            if (tour.problem() != null || tour.dates().isEmpty()) {
                skipped.add(tour.heading() + " (" + (tour.problem() == null ? "NO_DATES" : tour.problem()) + ")");
                continue;
            }
            found.add(new ListingImporter.Listing(PROGRAMME + "#" + Texts.slug(tour.name()), PROGRAMME, tour.name(),
                    normalised(tour, programme), json.writeValueAsString(Map.of("heading", tour.heading(), "page", tour.page(),
                            "text", tour.block())), pdf, "pdf"));
        }
        var result = listings.importAll(listings.operator("discover-india-tourism", "Discover India Tourism"), BASE,
                "discover-india-1", found);
        var summary = new Summary(result.listings(), result.unchanged(), result.processed(), result.vanished(), result.departures(), skipped);
        log.info("Discover India import finished: {}", summary);
        return summary;
    }

    private static Normalised normalised(DiscoverIndiaProgramme.Tour tour, DiscoverIndiaProgramme.Programme programme) {
        var evidence = new ArrayList<Evidence>();
        int page = tour.page();
        evidence.add(new Evidence("operator.name", FieldClass.CRITICAL, "Discover India Tourism", "DOCUMENT_OWNER", 1,
                "DISCOVER INDIA TOURISM", true, true));
        evidence.add(new Evidence("package.name", FieldClass.CRITICAL, tour.name(), "HEADING", page, tour.heading(), true, true));
        evidence.add(new Evidence("package.durationDays", FieldClass.CRITICAL, tour.days() == null ? null : tour.days().toString(),
                tour.days() == null ? "DURATION_NOT_SINGLE" : "STATED", page, tour.heading(), tour.days() != null, true));

        var departures = new ArrayList<Normalised.Departure>();
        for (var d : tour.dates()) {
            var e = new Evidence("departures[" + (d.date() == null ? d.raw() : d.date()) + "].date", FieldClass.CRITICAL,
                    d.date() == null ? null : d.date().toString(), d.note(), page, d.raw(), d.date() != null, true);
            evidence.add(e);
            if (d.date() != null) departures.add(new Normalised.Departure(d.date(), e));
        }
        String transport = programme.trainExcluded() != null || tour.airExtra() ? "EXCLUDED" : "UNKNOWN";
        var fares = new ArrayList<Normalised.Fare>();
        for (var f : tour.fares()) {
            var e = new Evidence("fares[" + f.passengerType() + "|" + f.occupancy() + "|" + f.ageMin() + "-" + f.ageMax() + "].amount",
                    FieldClass.CRITICAL, Long.toString(f.amountInr() * 100), "HEADS_IN_DOUBLE_ROOM", page, f.line(), true, true);
            evidence.add(e);
            fares.add(new Normalised.Fare(f.passengerType(), f.occupancy(), f.ageMin(), f.ageMax(), null, f.amountInr() * 100,
                    tour.gstExtra() ? "EXCLUDED" : "UNKNOWN", transport, e, null, null));
        }
        var contacts = programme.phones().stream().map(p -> new Normalised.Contact("PHONE", p)).collect(Collectors.toList());
        if (programme.email() != null) contacts.add(new Normalised.Contact("EMAIL", programme.email()));
        contacts.add(new Normalised.Contact("WEBSITE", BASE));
        // The programme gives night stays only, not a day-by-day itinerary.
        return new Normalised("Discover India Tourism", tour.name(), tour.days(), "STATED", departures, fares, List.of(), false,
                programme.includes() == null ? List.of() : List.of(programme.includes()),
                programme.excludes() == null ? List.of() : List.of(programme.excludes()), contacts, evidence);
    }
}

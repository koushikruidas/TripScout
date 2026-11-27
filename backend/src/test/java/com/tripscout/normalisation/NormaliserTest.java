package com.tripscout.normalisation;

import static org.assertj.core.api.Assertions.assertThat;

import com.tripscout.extraction.RawExtraction;
import com.tripscout.extraction.RawExtraction.Day;
import com.tripscout.extraction.RawExtraction.Departure;
import com.tripscout.extraction.RawExtraction.Fact;
import com.tripscout.extraction.RawExtraction.Fare;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Synthetic text only: no operator content in the repository. */
class NormaliserTest {
    private static final String P1 = """
            Test Travels
            Dooars Tour Itinerary 2026-27
            Date of Departures: 11-11, 15-12, 19-01-2027, 05-05-2028
            01 Leave the city. In Train
            02 Arrive and rest. Murti
            03 Return home. -
            """;
    private static final String P2 = """
            Tour Price: (PER PERSON)
            Rs. 20500/- + Train/Airfare (Double Occupancy)
            Rs. 9000/- + Train/Airfare (below 5yrs Kid with Bus Seat)
            Rs. 15000/- + Train/Airfare (05-11yrs Child Sharing Basis)
            GST Applicable On Total Tour Price
            """;

    private static final String DOUBLE = "Rs. 20500/- + Train/Airfare (Double Occupancy)";
    private static final String KID = "Rs. 9000/- + Train/Airfare (below 5yrs Kid with Bus Seat)";

    private static Departure date(String raw) {
        return new Departure(raw, 1, "Date of Departures: 11-11, 15-12, 19-01-2027, 05-05-2028");
    }

    private static Fare fare(long amount, String occupancy, String quote) {
        return new Fare(amount, "UNSTATED", null, null, occupancy, null, "EXCLUDED", "EXCLUDED", 2, quote);
    }

    private static Normalised run(List<Departure> dates, List<Fare> fares, List<Day> days) {
        var raw = new RawExtraction(new Fact("Test Travels", 1, "Test Travels"),
                new Fact("Dooars Tour Itinerary 2026-27", 1, "Dooars Tour Itinerary 2026-27"),
                new Fact("2026-27", 1, "2026-27"), null, null, List.of("999"), null, null, dates,
                new Fact("PER PERSON", 2, "Tour Price: (PER PERSON)"), fares, days, List.of(), List.of());
        return Normaliser.normalise(raw, List.of(P1, P2));
    }

    private static final List<Day> DAYS = List.of(new Day(1, "In Train", "Leave the city.", 1),
            new Day(2, "Murti", "Arrive and rest.", 1), new Day(3, null, "Return home.", 1));

    @Test
    void yearComesFromTheSeasonAndNothingOutsideItIsAccepted() {
        var n = run(List.of(date("11-11"), date("19-01-2027"), date("15-12"), date("05-05-2028")), List.of(), DAYS);
        assertThat(n.departures()).extracting(Normalised.Departure::date).containsExactly(
                LocalDate.of(2026, 11, 11), LocalDate.of(2027, 1, 19), LocalDate.of(2026, 12, 15));
        assertThat(n.evidence()).anyMatch(e -> "OUTSIDE_SEASON".equals(e.note()) && e.confidence() < 0.9);
    }

    @Test
    void unpaddedDayNumbersAndASeasonFromTheFileNameAreAccepted() {
        String page = "Hill Tour\nDeparture: 21-11\n1 Leave.\n2 Return.\n";
        var raw = new RawExtraction(null, null, null, null, null, List.of(), null, null,
                List.of(new Departure("21-11", 1, "Departure: 21-11")), null, List.of(),
                List.of(new Day(1, null, "Leave.", 1), new Day(2, null, "Return.", 1)), List.of(), List.of());
        var n = Normaliser.normalise(raw, List.of(page), "Hills 2026-2027.pdf");
        assertThat(n.durationDays()).isEqualTo(2);
        assertThat(n.departures()).extracting(Normalised.Departure::date).containsExactly(LocalDate.of(2026, 11, 21));
        assertThat(Normaliser.normalise(raw, List.of(page), "Hills.pdf").departures()).as("no season anywhere").isEmpty();
    }

    @Test
    void aTitleLineListingSeveralDatesIsADepartureList() {
        String page = "N.B. programme may change\nHILL TOUR: 20-10/29-10/22-11-2026\nArrive 10-12 hrs\n";
        String line = "HILL TOUR: 20-10/29-10/22-11-2026";
        var raw = new RawExtraction(null, new Fact("HILL TOUR", 1, "HILL TOUR"), null, null, null, List.of(), null, null,
                List.of(new Departure("20-10", 1, line), new Departure("10-12", 1, "Arrive 10-12 hrs")), null,
                List.of(), List.of(), List.of(), List.of());
        var n = Normaliser.normalise(raw, List.of(page), "Hill 2026-2027.pdf");
        assertThat(n.departures()).filteredOn(d -> d.evidence().confidence() >= 0.9)
                .extracting(Normalised.Departure::date).containsExactly(LocalDate.of(2026, 10, 20));
    }

    @Test
    void aYearWrittenEarlierInTheListCarriesForward() {
        String list = "Departure: 28-09, 22-03-2027, 05-04";
        var raw = new RawExtraction(null, null, new Fact("2026-27", 1, "2026-27"), null, null, List.of(), null, null,
                List.of(new Departure("28-09", 1, list), new Departure("05-04", 1, list)), null, List.of(), List.of(), List.of(), List.of());
        assertThat(Normaliser.normalise(raw, List.of("2026-27\n" + list)).departures())
                .extracting(Normalised.Departure::date).containsExactly(LocalDate.of(2026, 9, 28), LocalDate.of(2027, 4, 5));
    }

    @Test
    void inventedDateIsRejected() {
        var n = run(List.of(new Departure("01-02", 1, "Date of Departures: 01-02")), List.of(), DAYS);
        assertThat(n.departures()).isEmpty();
    }

    @Test
    void durationComesFromACompleteDayTableAndNightsAreNotComputed() {
        var n = run(List.of(), List.of(), DAYS);
        assertThat(n.durationDays()).isEqualTo(3);
        assertThat(n.durationNote()).isEqualTo("FROM_ITINERARY_DAY_TABLE");
        assertThat(run(List.of(), List.of(), DAYS.subList(0, 2)).durationDays()).as("table has a third row").isNull();
    }

    @Test
    void perPersonOccupancyFareIsAdultAndChildAgesComeFromTheLine() {
        var n = run(List.of(), List.of(fare(20500, "DOUBLE", DOUBLE), fare(9000, "UNKNOWN", KID)), DAYS);
        var adult = n.fares().get(0);
        assertThat(adult.passengerType()).isEqualTo("ADULT");
        assertThat(adult.comparable()).isTrue();
        assertThat(adult.taxStatus()).isEqualTo("EXCLUDED");
        assertThat(adult.transportStatus()).isEqualTo("EXCLUDED");
        assertThat(adult.evidence().confidence()).isGreaterThanOrEqualTo(0.9);
        var kid = n.fares().get(1);
        assertThat(kid.passengerType()).isEqualTo("CHILD");
        assertThat(kid.ageMax()).isEqualTo(4);
        assertThat(kid.seatBasis()).isEqualTo("BUS_SEAT");
        assertThat(kid.comparable()).isFalse();
        assertThat(kid.evidence().confidence()).isGreaterThanOrEqualTo(0.9);
        var older = run(List.of(), List.of(new Fare(15000, "CHILD", 5, 11, "SHARING", null, "EXCLUDED", "EXCLUDED", 2,
                "Rs. 15000/- + Train/Airfare (05-11yrs Child Sharing Basis)")), DAYS).fares().getFirst();
        assertThat(older.evidence().confidence()).as("'yrs' is not a second price").isGreaterThanOrEqualTo(0.9);
    }

    @Test
    void amountAttachedToTheWrongLineIsNotAccepted() {
        var wrongAmount = run(List.of(), List.of(fare(9000, "DOUBLE", DOUBLE)), DAYS).fares().getFirst();
        var wrongOccupancy = run(List.of(), List.of(fare(20500, "SINGLE", DOUBLE)), DAYS).fares().getFirst();
        var twoPricesInOneQuote = run(List.of(), List.of(fare(9000, "DOUBLE", DOUBLE + "\n" + KID)), DAYS).fares().getFirst();
        assertThat(List.of(wrongAmount, wrongOccupancy, twoPricesInOneQuote)).allMatch(f -> f.evidence().confidence() < 0.9);
    }

    @Test
    void contactsNotInTheDocumentAreDropped() {
        assertThat(run(List.of(), List.of(), DAYS).contacts()).isEmpty();
    }
}

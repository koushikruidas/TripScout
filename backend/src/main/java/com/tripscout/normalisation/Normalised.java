package com.tripscout.normalisation;

import java.time.LocalDate;
import java.util.List;

/** Output of normalisation: every value carries the evidence it came from. */
public record Normalised(
        String operatorName, String packageName, Integer durationDays, String durationNote,
        List<Departure> departures, List<Fare> fares, List<Day> itinerary, boolean itineraryComplete,
        List<String> inclusions, List<String> exclusions, List<Contact> contacts, List<Evidence> evidence, boolean datesOnRequest) {

    /** A tour with printed departure dates, the normal case. */
    public Normalised(String operatorName, String packageName, Integer durationDays, String durationNote, List<Departure> departures,
                      List<Fare> fares, List<Day> itinerary, boolean itineraryComplete, List<String> inclusions, List<String> exclusions,
                      List<Contact> contacts, List<Evidence> evidence) {
        this(operatorName, packageName, durationDays, durationNote, departures, fares, itinerary, itineraryComplete, inclusions,
                exclusions, contacts, evidence, false);
    }

    public enum FieldClass { CRITICAL, IMPORTANT, OPTIONAL }

    public record Evidence(String fieldPath, FieldClass fieldClass, String value, String note, Integer page, String quote,
                           boolean quoteVerified, boolean bindingVerified) {
        /** Blueprint §6.2: min(evidence tier, binding cap). Text-layer exact = tier A, no evidence = tier D. */
        public double confidence() {
            return Math.min(quoteVerified ? 0.97 : 0.30, bindingVerified ? 1.0 : 0.60);
        }
    }

    public record Departure(LocalDate date, Evidence evidence) {}

    public record Fare(String passengerType, String occupancy, Integer ageMin, Integer ageMax, String seatBasis,
                       long amountMinor, String taxStatus, String transportStatus, Evidence evidence,
                       LocalDate departureDate, String transportNote) {
        /** Identity of a fare across versions; a fare tied to one departure includes its date. */
        public String key() {
            return passengerType + "|" + occupancy + "|" + ageMin + "-" + ageMax + "|PER_PERSON"
                    + (departureDate == null ? "" : "|" + departureDate);
        }

        public boolean comparable() {
            return passengerType.equals("ADULT") && occupancy.equals("DOUBLE")
                    && !taxStatus.equals("UNKNOWN") && !transportStatus.equals("UNKNOWN");
        }

        public String basisCode() {
            return comparable() ? "ADULT_DOUBLE_PP|TAX_" + taxStatus + "|TRANSPORT_" + transportStatus : null;
        }
    }

    public record Day(int day, String description, String nightStay) {}

    public record Contact(String type, String value) {}
}

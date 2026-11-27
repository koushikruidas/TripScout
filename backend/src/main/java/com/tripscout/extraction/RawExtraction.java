package com.tripscout.extraction;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.util.List;

/** Mirrors resources/extraction/schema-v0.json. Everything here is untrusted until verified. */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record RawExtraction(
        Fact operatorName, Fact packageTitle, Fact season, Integer statedDays, Integer statedNights,
        List<String> phones, String email, String website, List<Departure> departures,
        Fact pricingBasisHeading, List<Fare> fares, List<Day> itinerary,
        List<String> inclusions, List<String> exclusions) {

    public record Fact(String value, Integer page, String quote) {}

    public record Departure(String raw, int page, String quote) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Fare(long amountInr, String passengerType, Integer ageMin, Integer ageMax, String occupancy,
                       String seatOrBedNote, String transportFare, String tax, int page, String quote) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Day(int day, String nightStay, String program, int page) {}
}

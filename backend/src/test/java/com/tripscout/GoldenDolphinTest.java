package com.tripscout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tripscout.extraction.PdfText;
import com.tripscout.extraction.RawExtraction;
import com.tripscout.normalisation.Normalised;
import com.tripscout.normalisation.Normaliser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Real brochures + recorded model output. Dates and fares were confirmed by the product owner on 2026-11-27.
 * Skipped when the (git-ignored) fixtures are not present.
 */
class GoldenDolphinTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "arunachal|12|2026-09-25 2026-10-15 2026-10-20 2026-10-27 2026-11-05 2026-11-15 2027-03-08 2027-03-18 2027-03-28|33000 31000 45000|27000 13000",
        "dooars|8|2026-04-03 2026-04-24 2026-05-22 2026-11-11 2026-11-23 2026-12-15 2027-01-19 2027-02-19 2027-03-26|20500 18500 30500|15000 9000",
        "east-sikkim|8|2026-04-18 2026-04-27 2026-05-12 2026-05-23 2026-10-31 2026-11-13 2026-11-21 2026-12-04 2027-03-22|16500 24000|",
        "gujarat-diu|16|2026-10-29 2026-11-21 2026-12-12 2026-12-26 2027-01-19 2027-02-20|35000 33000 50000|27000 16000",
        "kashmir-sxr|7|2026-09-28 2026-10-17 2026-10-21 2026-10-30 2027-03-22 2027-03-26 2027-03-30|31000 29000 45000|23000 12000",
        "kashmir-vaishnodevi|13|2026-09-25 2026-10-14 2026-10-18 2026-10-27 2027-03-19 2027-03-23 2027-03-27|34000 32000 48000|26000 15000"})
    void matchesVerifiedFacts(String slug, int days, String dates, String adult, String child) throws IOException {
        Path pdf = Path.of("../fixtures/brochures/dolphin", slug + ".pdf");
        Path recording = Path.of("../fixtures/extractions/v0", slug + ".result.json");
        assumeTrue(Files.exists(pdf) && Files.exists(recording), "fixtures not available");

        var json = new ObjectMapper();
        var raw = json.treeToValue(json.readTree(recording.toFile()).get("structured_output"), RawExtraction.class);
        var n = Normaliser.normalise(raw, PdfText.pages(Files.readAllBytes(pdf)));

        assertThat(n.durationDays()).isEqualTo(days);
        assertThat(n.departures()).filteredOn(d -> d.evidence().confidence() >= 0.9)
                .extracting(d -> d.date().toString()).containsExactlyInAnyOrder(dates.split(" "));
        assertThat(amounts(n, "ADULT")).containsExactlyInAnyOrder(adult.split(" "));
        assertThat(amounts(n, "CHILD")).containsExactlyInAnyOrder(child == null ? new String[0] : child.split(" "));
    }

    private static List<String> amounts(Normalised n, String passenger) {
        return n.fares().stream().filter(f -> f.passengerType().equals(passenger) && f.evidence().confidence() >= 0.9)
                .map(f -> Long.toString(f.amountMinor() / 100)).toList();
    }
}

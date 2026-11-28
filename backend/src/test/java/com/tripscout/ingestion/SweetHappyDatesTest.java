package com.tripscout.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class SweetHappyDatesTest {
    private static java.util.List<LocalDate> read(String line) {
        return SweetHappyImporter.dates(line, 2026).stream().map(SweetHappyImporter.Written::date).toList();
    }

    @Test
    void takesTheSeasonUntilAYearIsWrittenAndCarriesItForward() {
        assertThat(read("(a) 20th Sep. (b) 20th Dec. (c) 20th Jan. 2027 (d)14th Feb."))
                .containsExactly(LocalDate.of(2026, 9, 20), LocalDate.of(2026, 12, 20), LocalDate.of(2027, 1, 20), LocalDate.of(2027, 2, 14));
        assertThat(read("2 Apr, 10 Mar 2027, 26 Mar"))
                .containsExactly(LocalDate.of(2026, 4, 2), LocalDate.of(2027, 3, 10), LocalDate.of(2027, 3, 26));
        assertThat(read("(a) 24th Dec. (b) 22nd Jan.")).containsExactly(LocalDate.of(2026, 12, 24), LocalDate.of(2027, 1, 22));
    }

    @Test
    void withholdsFromTheFirstDateThatBreaksTheOrder() {
        assertThat(read("(e) 24th Dec, (f) 9th Jan, 2026 (g) 14th Feb."))
                .containsExactly(LocalDate.of(2026, 12, 24), null, null);
    }
}

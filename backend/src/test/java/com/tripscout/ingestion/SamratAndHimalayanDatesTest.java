package com.tripscout.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class SamratAndHimalayanDatesTest {
    @Test
    void samratMonthListsFollowTheLeafletSeason() {
        assertThat(SamratImporter.dates("Apr. 25 | Dec. 5, 12 Jan. 02 | Mar. 20")).containsExactly(LocalDate.of(2026, 4, 25),
                LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 12), LocalDate.of(2027, 1, 2), LocalDate.of(2027, 3, 20));
    }

    @Test
    void aTourOverNewYearStartsInTheEarlierYear() {
        assertThat(HimalayanYatraImporter.startDate("Dec 27 — Jan 02, 2027")).isEqualTo(LocalDate.of(2026, 12, 27));
        assertThat(HimalayanYatraImporter.startDate("Jan 23 — Jan 26, 2027")).isEqualTo(LocalDate.of(2027, 1, 23));
    }
}

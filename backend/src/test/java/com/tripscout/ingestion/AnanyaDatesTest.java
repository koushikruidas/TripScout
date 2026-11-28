package com.tripscout.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class AnanyaDatesTest {
    @Test
    void yearLabelsAndOwnYearsAreHonoured() {
        assertThat(AnanyaSpecialImporter.dates("2026: 21/11, 20/12/26. 31/12, 22/1/2027, 5/02"))
                .containsExactly(LocalDate.of(2026, 11, 21), LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 31),
                        LocalDate.of(2027, 1, 22), LocalDate.of(2027, 2, 5));
        assertThat(AnanyaSpecialImporter.dates("Any Date (Date of Party's Choice)")).isEmpty();
        assertThat(AnanyaSpecialImporter.dates("10/5, 17/5")).as("no year anywhere").isEmpty();
    }
}

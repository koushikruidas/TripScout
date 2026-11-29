package com.tripscout.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class RockyDatesTest {
    @Test
    void startsAtTheFirstWrittenYearAndCarriesItForward() {
        assertThat(RockyImporter.dates("21/9, 14/12/26, 25/1/27, 22/2")).containsExactly(LocalDate.of(2026, 12, 14),
                LocalDate.of(2027, 1, 25), LocalDate.of(2027, 2, 22));
        assertThat(RockyImporter.dates("25/12/26, 8/1")).containsExactly(LocalDate.of(2026, 12, 25), LocalDate.of(2027, 1, 8));
        assertThat(RockyImporter.dates("21/3, 11/4")).isEmpty();
    }
}

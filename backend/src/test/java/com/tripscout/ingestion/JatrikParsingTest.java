package com.tripscout.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.tripscout.normalisation.Normalised;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class JatrikParsingTest {
    @Test
    void readsBothWaysOfWritingDays() {
        assertThat(JatrikImporter.itinerary("DAY 01 :Start from Howrah DAY 02 :Arrive")).extracting(Normalised.Day::day).containsExactly(1, 2);
        assertThat(JatrikImporter.itinerary("1 st Day-Dep. Shalimar 2 nd Day-On the way.")).extracting(Normalised.Day::description)
                .containsExactly("Dep. Shalimar", "On the way.");
    }

    @Test
    void refusesImpossibleDates() {
        assertThat(JatrikImporter.date("20..01.2027")).isEqualTo(LocalDate.of(2027, 1, 20));
        assertThat(JatrikImporter.date("22.01.27")).isEqualTo(LocalDate.of(2027, 1, 22));
        assertThat(JatrikImporter.date("22.12.202026")).isNull();
    }
}

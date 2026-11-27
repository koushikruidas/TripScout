package com.tripscout.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Synthetic text shaped like the programme PDF. */
class DiscoverIndiaProgrammeTest {
    private static List<String> accepted(String list) {
        return DiscoverIndiaProgramme.dates(list, 2026).stream().filter(d -> d.date() != null).map(d -> d.date().toString()).toList();
    }

    @Test
    void aWrittenYearCarriesForwardIncludingApril() {
        assertThat(accepted("25/09/2026, 16/10, 16/03/2027, 26/03, 05/04"))
                .containsExactly("2026-09-25", "2026-10-16", "2027-03-16", "2027-03-26", "2027-04-05");
    }

    @Test
    void datesContradictedByALaterWrittenYearAreDropped() {
        assertThat(accepted("24/10/2027, 14/11, 07/12, 16/01/2027, 06/02")).containsExactly("2027-01-16", "2027-02-06");
        assertThat(accepted("16/10/2026, 12/09")).containsExactly("2026-10-16");
    }

    @Test
    void eachTourKeepsItsOwnDatesAndPrices() {
        var programme = DiscoverIndiaProgramme.parse(List.of("""
                Tour Program 2026-27
                01. ONLY GOA (A.C. TRANSPORT) – (08 DAYS)
                Date of Journey:
                16/01/2027, 06/02
                Night Stay: Goa (4 Nights)
                Tour Price:
                ADULT (per Head) (2 Heads in a DBR): ₹13,900/-
                ADULT (per Head) (3 Heads in a DBR): ₹12,900/-
                Child (5 yrs. to 11 yrs.): ₹9,500/-
                Kids (Below 5 to 2 yrs.): ₹6,900/- 02. VIZAG WITH ARAKU VALLEY (Transport AC) – 5/6 DAYS
                Date of Journey: 14/02/2027
                Tour Price:
                ADULT (per Head) (2 Heads in a DBR): ₹9,900/-
                """));
        assertThat(programme.tours()).hasSize(2);
        var goa = programme.tours().getFirst();
        assertThat(goa.name()).isEqualTo("Only Goa");
        assertThat(goa.days()).isEqualTo(8);
        assertThat(goa.dates()).extracting(DiscoverIndiaProgramme.Date::date)
                .containsExactly(LocalDate.of(2027, 1, 16), LocalDate.of(2027, 2, 6));
        assertThat(goa.fares()).extracting(f -> f.passengerType() + " " + f.occupancy() + " " + f.ageMin() + "-" + f.ageMax() + " " + f.amountInr())
                .containsExactly("ADULT DOUBLE null-null 13900", "ADULT TRIPLE null-null 12900", "CHILD UNKNOWN 5-11 9500",
                        "CHILD UNKNOWN 2-4 6900");
        assertThat(programme.tours().get(1).days()).as("two possible lengths").isNull();
        assertThat(programme.tours().get(1).fares()).hasSize(1);
    }
}

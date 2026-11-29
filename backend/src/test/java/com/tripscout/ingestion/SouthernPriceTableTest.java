package com.tripscout.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SouthernPriceTableTest {
    @Test
    void readsTheStartTownFromDayOne() {
        assertThat(SouthernImporter.startTown("Delhi-Haridwar (205 km)", "Board the vehicle from Hotel Southern, Karol Bagh, New Delhi")).isEqualTo("Delhi");
        assertThat(SouthernImporter.startTown("ARRIVE PORT BLAIR", "On arrive at Port Blair airport")).isEqualTo("Port Blair");
        assertThat(SouthernImporter.startTown("IXB Airport to Gangtok", "As you begin")).isNull();
    }

    @Test
    void picksTheColumnForTheDepartureMonth() {
        String table = "<table><tr><th></th><th>Jul-2026 To Mar-2027, Jul-2027 To Mar-2028</th><th>Apr-2027 To Jun-2027</th></tr>"
                + "<tr><td>Adult on Twin Sharing</td><td>32,290/- <span>( 35,764 )</span></td><td>33,290/- </td></tr></table>";
        var fares = SouthernImporter.fares(table, List.of(LocalDate.of(2027, 3, 1), LocalDate.of(2027, 4, 3), LocalDate.of(2026, 1, 1)),
                "EXCLUDED", new ArrayList<>());
        assertThat(fares).extracting(f -> f.departureDate() + " " + f.amountMinor())
                .containsExactly("2027-03-01 3229000", "2027-04-03 3329000");
    }
}

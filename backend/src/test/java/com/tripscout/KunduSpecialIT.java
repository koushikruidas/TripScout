package com.tripscout;

import static org.assertj.core.api.Assertions.assertThat;

import com.tripscout.ingestion.KunduSpecialImporter;
import com.tripscout.ingestion.WebPages;
import com.tripscout.publication.Publisher;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The website importer against synthetic pages shaped like the real site. */
@SpringBootTest(properties = {"tripscout.llm.provider=fake", "tripscout.check.enabled=false", "tripscout.storage-dir=build/it-documents"})
@Testcontainers
@Import(PipelineIT.Fakes.class)
class KunduSpecialIT {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final String BASE = "https://kunduspecial.co.in";
    private static final String RULES = "<p>All the rooms are Twin sharing.</p><p>Booking amount per person Rs.5000</p>"
            + "<p>GST @ 5% will be applicable as per Act</p><p>Ph: 91 33 1111 2222</p>";

    private record Dep(String yyyymmdd, int fare) {}

    private static String block(Dep d) {
        return "<div class='date-group-holder' id='" + d.yyyymmdd() + "'><div class='package-holder'><div class='package-info'>"
                + "<h5>Kerala " + d.yyyymmdd() + "</h5><p class='package-desc'>Kochi - Munnar (3 Days) (Excluding Railfare)</p>"
                + "<span class='detail-item'><strong>Duration:</strong> 2 days</span>"
                + "<span class='detail-item'><strong>Fare:</strong> ₹" + d.fare() + ".00</span></div>"
                + "<div class='package-itinerary'><div class='row header'><div class='cell'>Day</div></div>"
                + "<div class='row'><div class='cell'>1</div><div class='cell'>Kochi</div><div class='cell'>Arrive.</div></div>"
                + "<div class='row'><div class='cell'>2</div><div class='cell'>----</div><div class='cell'>Return.</div></div></div></div></div>";
    }

    private static String row(Dep d) {
        String id = d.yyyymmdd();
        String month = java.time.Month.of(Integer.parseInt(id.substring(4, 6))).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH);
        return "<div>" + month + "-" + id.substring(0, 4) + "-" + id.substring(6) + "</div><div>Kerala</div><div>Days: 2</div><div>Fare: " + d.fare() + ".00</div>";
    }

    private static WebPages site(List<Dep> onPage, List<Dep> onSchedule, String rules) {
        return url -> {
            if (url.endsWith("/tours/")) return "<a href='" + BASE + "/tour/kerala/'>Kerala</a>";
            if (url.endsWith("/rules-and-regulations/")) return rules;
            if (url.endsWith("/date-of-journey/")) return onSchedule.stream().map(KunduSpecialIT::row).reduce("", String::concat);
            return "<h2>Kerala</h2>" + onPage.stream().map(KunduSpecialIT::block).reduce("", String::concat);
        };
    }

    @Autowired KunduSpecialImporter importer;
    @Autowired Publisher publisher;
    @Autowired JdbcClient db;

    private List<String> offers() {
        return db.sql("SELECT departure_date || ' ' || coalesce((amount_minor / 100)::text, '-') FROM search_offer ORDER BY 1")
                .query(String.class).list();
    }

    @Test
    void datedFaresFollowTheSiteTheScheduleAndTheRules() throws Exception {
        var a = new Dep("20270110", 30000);
        var b = new Dep("20270220", 32000);
        var c = new Dep("20270301", 33000);
        var d = new Dep("20270310", 34000);
        // c is missing from the schedule page, so its price is not confirmed.
        var first = importer.run(site(List.of(a, b, c, d), List.of(a, b, d), RULES));
        assertThat(first.processed()).isEqualTo(1);
        assertThat(first.notOnSchedule()).isEqualTo(1);
        assertThat(offers()).as("a new source waits for approval").isEmpty();
        publisher.approve("kundu-special-kerala", "test");
        assertThat(offers()).containsExactly("2027-01-10 30000", "2027-02-20 32000", "2027-03-01 -", "2027-03-10 34000");

        assertThat(importer.run(site(List.of(a, b, c, d), List.of(a, b, d), RULES)).unchanged()).isEqualTo(1);

        // Source now trusted: one date's price moves a little, another date is gone from the page.
        db.sql("UPDATE source SET trust_mode = 'ON'").update();
        var dearer = new Dep("20270220", 33000);
        importer.run(site(List.of(a, dearer, d), List.of(a, dearer, d), RULES));
        assertThat(offers()).containsExactly("2027-01-10 30000", "2027-02-20 33000", "2027-03-10 34000");

        // A page that suddenly shows nothing is treated as a broken read, not as mass cancellation.
        var before = offers();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> importer.run(site(List.of(), List.of(), RULES)))
                .hasMessageContaining("layout may have changed");
        assertThat(offers()).isEqualTo(before);

        // An itinerary that doesn't match the stated length is kept as published and marked partial;
        // two different stated lengths hold the listing.
        WebPages good = site(List.of(a, dearer, d), List.of(a, dearer, d), RULES);
        importer.run(url -> url.contains("/tour/") ? good.get(url).replace("<div class='cell'>2</div>", "<div class='cell'>1</div>") : good.get(url));
        assertThat(db.sql("SELECT itinerary_status FROM tour_package").query(String.class).single()).isEqualTo("PARTIAL");
        assertThat(db.sql("SELECT jsonb_array_length(itinerary->'data') FROM tour_package").query(Integer.class).single()).isEqualTo(2);
        importer.run(url -> url.contains("/tour/") ? good.get(url).replace("(Excluding Railfare)", "(2 Nights / 3 Days)") : good.get(url));
        assertThat(db.sql("SELECT count(*) FROM review_item WHERE kind = 'REVISION_HELD'").query(Long.class).single()).isEqualTo(1);
        assertThat(offers()).isEqualTo(before);

        // Travel partly included: kept apart from both "included" and "extra", with the operator's wording.
        db.sql("UPDATE source SET trust_mode = 'ON'").update();
        importer.run(url -> url.contains("/tour/")
                ? good.get(url).replace("(Excluding Railfare)", "(Including Kochi Airfare & Excluding Kolkata Airfare)") : good.get(url));
        assertThat(db.sql("SELECT DISTINCT transport_fare_status || ' | ' || transport_note FROM fare_option WHERE publication_state = 'PUBLISHED'")
                .query(String.class).list()).containsExactly("PARTIALLY_INCLUDED | Including Kochi Airfare & Excluding Kolkata Airfare");
        importer.run(good);

        // The rules page stops saying rooms are twin sharing: prices lose their basis and are withdrawn.
        importer.run(site(List.of(a, dearer, d), List.of(a, dearer, d), "<p>GST @ 5% applies</p>"));
        assertThat(offers()).containsExactly("2027-01-10 -", "2027-02-20 -", "2027-03-10 -");
    }
}

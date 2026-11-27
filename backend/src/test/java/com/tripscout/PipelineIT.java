package com.tripscout;

import static com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers.openApi;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tripscout.extraction.LlmExtractionClient;
import com.tripscout.ingestion.IngestService;
import com.tripscout.publication.Publisher;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Whole slice on a real Postgres with synthetic brochures: probation, publish, idempotency, search, contract. */
@SpringBootTest(properties = {"tripscout.llm.provider=fake", "tripscout.check.enabled=false", "tripscout.storage-dir=../backend/target/it-documents"})
@AutoConfigureMockMvc
@Testcontainers
@Import(PipelineIT.Fakes.class)
class PipelineIT {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final String CONTRACT = "../contracts/openapi.yaml";

    @TestConfiguration
    @ConditionalOnProperty(name = "tripscout.llm.provider", havingValue = "fake")
    static class Fakes {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-11-27T06:00:00Z"), ZoneId.of("Asia/Kolkata"));
        }

        /** Marks text as translated and keeps its numbers, except for one line where it drops them. */
        @Bean
        com.tripscout.translation.TranslationClient fakeTranslator() {
            return new com.tripscout.translation.TranslationClient() {
                public List<String> toBengali(List<String> texts) {
                    return texts.stream().map(t -> t.equals("All meals") ? "বাংলা 99999" : "বাংলা " + t).toList();
                }

                public String modelId() {
                    return "fake";
                }
            };
        }

        /** Stands in for the model: reports what the synthetic page says. */
        @Bean
        LlmExtractionClient fakeModel(ObjectMapper json) {
            return (name, pages) -> {
                try {
                    String text = pages.getFirst();
                    String title = text.lines().filter(l -> l.contains("Itinerary")).findFirst().orElseThrow().strip();
                    String dates = text.lines().filter(l -> l.startsWith("Departure dates:")).findFirst().orElseThrow().strip();
                    String price = text.lines().filter(l -> l.startsWith("Rs.")).findFirst().orElseThrow().strip();
                    var departures = new ArrayList<Map<String, Object>>();
                    for (String d : dates.substring("Departure dates:".length()).split(",")) {
                        departures.add(Map.of("raw", d.strip(), "page", 1, "quote", dates));
                    }
                    var out = Map.of(
                            "operator_name", Map.of("value", "Test Travels", "page", 1, "quote", "Test Travels"),
                            "package_title", Map.of("value", title, "page", 1, "quote", title),
                            "season", Map.of("value", "2026-27", "page", 1, "quote", "2026-27"),
                            "departures", departures,
                            "pricing_basis_heading", Map.of("value", "PER PERSON", "page", 1, "quote", "Tour Price: (PER PERSON)"),
                            "fares", List.of(Map.of("amount_inr", Integer.parseInt(price.replaceAll("^Rs\\. (\\d+).*", "$1")),
                                    "passenger_type", "UNSTATED", "occupancy", "DOUBLE", "page", 1, "quote", price)),
                            "itinerary", List.of(Map.of("day", 1, "program", "Leave the city.", "page", 1),
                                    Map.of("day", 2, "program", "Return home.", "page", 1)),
                            "phones", List.of("033-1111-2222"), "inclusions", List.of("All meals"), "exclusions", List.of());
                    return new LlmExtractionClient.Result(json.writeValueAsString(out), "fake", 0, 0, 0);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            };
        }
    }

    @Autowired IngestService ingest;
    @Autowired com.tripscout.translation.Translations translations;
    @Autowired Publisher publisher;
    @Autowired JdbcClient db;
    @Autowired MockMvc mvc;

    static IngestService.Document brochure(String file, String place, String dates, int price) throws IOException {
        try (var doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
            var page = new PDPage();
            doc.addPage(page);
            try (var c = new PDPageContentStream(doc, page)) {
                c.beginText();
                c.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                c.setLeading(14);
                c.newLineAtOffset(50, 740);
                for (String line : List.of("Test Travels  Phone 033-1111-2222", place + " Tour Itinerary 2026-27",
                        "Departure dates: " + dates, "01 Leave the city.", "02 Return home.", "Tour Price: (PER PERSON)",
                        "Rs. " + price + " + Train fare (Double Occupancy)", "GST Applicable", "All meals")) {
                    c.showText(line);
                    c.newLine();
                }
                c.endText();
            }
            doc.save(out);
            return new IngestService.Document(file, file, null, out.toByteArray());
        }
    }

    private IngestService.Result run(IngestService.Document d) throws IOException {
        return ingest.ingest("Test Travels", "MANUAL_UPLOAD", "manual:test", d);
    }

    private long count(String table) {
        return db.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }

    @Test
    void probationThenAutomaticPublishingSearchAndImmutability() throws Exception {
        var kashmir = brochure("k.pdf", "Kashmir", "15-10, 22-03-2027", 31000);
        var first = run(kashmir);
        assertThat(first.status()).isEqualTo("PROBATION");
        mvc.perform(get("/api/v1/public/packages/" + first.slug())).andExpect(status().isNotFound());

        // Same bytes again: nothing new is written.
        long evidence = count("field_evidence");
        long reviews = count("review_item");
        assertThat(run(kashmir).status()).isEqualTo("NO_CHANGE");
        assertThat(count("field_evidence")).isEqualTo(evidence);
        assertThat(count("review_item")).isEqualTo(reviews);

        var second = run(brochure("d.pdf", "Dooars", "15-12", 20500));
        var third = run(brochure("g.pdf", "Gujarat", "26-12", 35000));
        var fourth = run(brochure("a.pdf", "Arunachal", "08-03-2027", 33000));
        publisher.approve(first.slug(), "test");
        publisher.approve(second.slug(), "test");
        assertThat(publisher.approve(third.slug(), "test")).as("third approval releases the waiting package")
                .containsExactly(third.slug(), fourth.slug());
        assertThat(run(brochure("e.pdf", "East Sikkim", "04-12", 16500)).status()).isEqualTo("AUTO_PUBLISH");

        // A different file for an already published tour never overwrites it.
        assertThat(run(brochure("k2.pdf", "Kashmir", "22-03-2027", 49000)).status()).isEqualTo("HOLD");
        // No upcoming departure, or unknown destination: held, nothing created.
        long packages = count("tour_package");
        assertThat(run(brochure("old.pdf", "Dooars Old", "15-10", 1000)).status()).isEqualTo("HOLD");
        assertThat(run(brochure("x.pdf", "Atlantis", "15-12", 1000)).status()).isEqualTo("HOLD");
        assertThat(count("tour_package")).isEqualTo(packages);

        mvc.perform(get("/api/v1/public/packages/" + first.slug())).andExpect(status().isOk())
                .andExpect(openApi().isValid(CONTRACT))
                .andExpect(jsonPath("$.departures.length()").value(1))          // the past October date is hidden
                .andExpect(jsonPath("$.departures[0].date").value("2027-03-22"))
                .andExpect(jsonPath("$.durationDays").value(2))
                .andExpect(jsonPath("$.fares[0].passengerType").value("ADULT"))
                .andExpect(jsonPath("$.fares[0].price.amountMinor").value(3100000));

        for (String alias : List.of("kasmir", "কাশ্মীর", "Kashmir tour from Kolkata")) {
            mvc.perform(get("/api/v1/public/search").param("destination", alias)).andExpect(status().isOk())
                    .andExpect(openApi().isValid(CONTRACT))
                    .andExpect(jsonPath("$.totalItems").value(1))
                    .andExpect(jsonPath("$.items[0].cardOffer.departureDate").value("2027-03-22"));
        }
        // A tour in East Sikkim is also found under Sikkim.
        mvc.perform(get("/api/v1/public/search").param("destination", "sikkim")).andExpect(jsonPath("$.totalItems").value(1));
        // With a month selected, the card shows only that month's date and price.
        mvc.perform(get("/api/v1/public/search").param("destination", "kashmir").param("month", "2027-03"))
                .andExpect(openApi().isValid(CONTRACT))
                .andExpect(jsonPath("$.items[0].twinPrice.departureDate").value("2027-03-22"))
                .andExpect(jsonPath("$.items[0].nextTwinPrice.departureDate").value("2027-03-22"));
        // Month and budget must hold on the same departure and fare.
        mvc.perform(get("/api/v1/public/search").param("month", "2026-12").param("maxPrice", "21000").param("sort", "PRICE"))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].cardOffer.price.amountMinor").value(1650000));

        mvc.perform(get("/api/v1/public/destinations")).andExpect(openApi().isValid(CONTRACT))
                .andExpect(jsonPath("$[0].tourCount").value(1));
        mvc.perform(get("/api/v1/public/operators")).andExpect(openApi().isValid(CONTRACT))
                .andExpect(jsonPath("$[0].slug").value("test-travels"));

        var summary = translations.translatePending();
        assertThat(summary.translated()).isPositive();
        assertThat(summary.remaining()).isZero();
        mvc.perform(get("/api/v1/public/packages/" + first.slug()).param("locale", "bn")).andExpect(openApi().isValid(CONTRACT))
                .andExpect(jsonPath("$.name").value("বাংলা Kashmir Tour"))
                .andExpect(jsonPath("$.itinerary[0].description").value("বাংলা Leave the city."))
                .andExpect(jsonPath("$.places[0].name").value("কাশ্মীর"))
                .andExpect(jsonPath("$.fares[0].price.amountMinor").value(3100000));
        mvc.perform(get("/api/v1/public/packages/" + first.slug())).andExpect(jsonPath("$.name").value("Kashmir Tour"));

        assertThat(count("revision_evidence")).isPositive();
        assertThatThrownBy(() -> db.sql("DELETE FROM field_evidence").update()).hasMessageContaining("append-only");
    }
}

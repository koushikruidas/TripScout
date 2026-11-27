package com.tripscout;

import static org.assertj.core.api.Assertions.assertThat;

import com.tripscout.ingestion.Drive;
import com.tripscout.ingestion.IngestService;
import com.tripscout.ingestion.SourceCheck;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Nightly check and brochure revisions against a fake Drive folder with synthetic brochures. */
@SpringBootTest(properties = {"tripscout.llm.provider=fake", "tripscout.check.enabled=false",
        "tripscout.rules.probation-count=0", "tripscout.storage-dir=target/it-documents"})
@Testcontainers
@Import({PipelineIT.Fakes.class, RevisionIT.FakeDrive.class})
class RevisionIT {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final Map<String, IngestService.Document> FOLDER = new LinkedHashMap<>();

    @TestConfiguration
    static class FakeDrive {
        @Bean
        @Primary
        Drive folder() {
            return new Drive() {
                public IngestService.Document fetch(String id) {
                    return FOLDER.get(id);
                }

                public List<RemoteFile> list(String folderId) {
                    return FOLDER.values().stream().map(d -> new RemoteFile(d.externalId(), d.name(), sha(d.bytes()))).toList();
                }
            };
        }
    }

    private static String sha(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Autowired IngestService ingest;
    @Autowired SourceCheck check;
    @Autowired com.tripscout.publication.Reviews reviews;
    @Autowired JdbcClient db;

    private static IngestService.Document version(String id, String dates, int price) throws IOException {
        var doc = PipelineIT.brochure(id, "Kashmir", dates, price);
        return new IngestService.Document("file-" + id, id, null, doc.bytes());
    }

    private List<String> departures() {
        return db.sql("SELECT departure_date || ' ' || source_presence FROM tour_departure ORDER BY departure_date").query(String.class).list();
    }

    private List<Long> fares() {
        return db.sql("SELECT amount_minor / 100 FROM fare_option WHERE publication_state = 'PUBLISHED'").query(Long.class).list();
    }

    private long count(String sql) {
        return db.sql(sql).query(Long.class).single();
    }

    private void publishNewVersion(String dates, int price) throws IOException {
        FOLDER.put("file-k", version("k", dates, price));
        check.checkAll();
    }

    @Test
    void nightlyCheckAppliesRevisionsSafely() throws Exception {
        FOLDER.put("file-k", version("k", "22-03-2027, 26-03-2027, 30-03-2027", 31000));
        // Probation count 0 still starts a source on PROBATION; switch it on as an approved source would be.
        ingest.ingest("Test Travels", "GOOGLE_DRIVE_FOLDER", "folder-1", FOLDER.get("file-k"));
        db.sql("UPDATE source SET trust_mode = 'ON'").update();
        db.sql("UPDATE tour_package SET publication_status = 'PUBLISHED'").update();

        var quiet = check.checkAll();
        assertThat(quiet.unchanged()).isEqualTo(1);
        assertThat(quiet.processed()).isZero();
        assertThat(count("SELECT count(*) FROM package_revision")).isEqualTo(1);

        // +5% price, one date added, one removed from the same file: all applied.
        publishNewVersion("22-03-2027, 26-03-2027, 31-03-2027", 32500);
        assertThat(departures()).containsExactly("2027-03-22 CONFIRMED_IN_LATEST", "2027-03-26 CONFIRMED_IN_LATEST",
                "2027-03-30 WITHDRAWN_BY_SOURCE", "2027-03-31 CONFIRMED_IN_LATEST");
        assertThat(fares()).containsExactly(32500L);
        assertThat(count("SELECT count(*) FROM search_offer WHERE departure_date = '2027-03-30'")).isZero();
        assertThat(count("SELECT count(*) FROM package_revision")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM change_set")).isEqualTo(1);

        // +50%: neither the old nor the new price is shown, and it stays that way on later versions.
        publishNewVersion("22-03-2027, 26-03-2027, 31-03-2027", 48750);
        assertThat(fares()).isEmpty();
        assertThat(count("SELECT count(*) FROM review_item WHERE kind = 'MATERIAL_CHANGE' AND status = 'OPEN'")).isEqualTo(1);
        publishNewVersion("22-03-2027, 26-03-2027, 31-03-2027, 05-03-2027", 48750);
        assertThat(fares()).isEmpty();

        // The admin accepts the new price: it goes live as a new, audited revision.
        var item = reviews.open().stream().filter(i -> i.kind().equals("MATERIAL_CHANGE")).findFirst().orElseThrow();
        reviews.act(item.id(), com.tripscout.publication.Reviews.Action.ACCEPT_PRICE, "test");
        assertThat(fares()).containsExactly(48750L);
        assertThat(count("SELECT count(*) FROM search_offer WHERE amount_minor = 4875000")).isPositive();
        assertThat(count("SELECT count(*) FROM package_revision WHERE cause = 'ADMIN_EDIT'")).isEqualTo(1);
        assertThat(reviews.open()).noneMatch(i -> i.kind().equals("MATERIAL_CHANGE"));

        // Re-applying the rules to the stored reading changes nothing.
        assertThat(ingest.reprocess("k").status()).isEqualTo("NO_MATERIAL_CHANGE");

        // Most dates disappearing at once is held; published data does not move.
        var before = departures();
        publishNewVersion("15-12", 48750);
        assertThat(departures()).isEqualTo(before);
        assertThat(count("SELECT count(*) FROM review_item WHERE kind = 'REVISION_HELD'")).isEqualTo(1);

        // New and vanished files are reported once, never ingested or acted on.
        FOLDER.put("file-new", version("new", "15-12", 100));
        FOLDER.remove("file-k");
        check.checkAll();
        check.checkAll();
        assertThat(count("SELECT count(*) FROM review_item WHERE kind = 'NEW_FILE_IN_SOURCE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM review_item WHERE kind = 'SOURCE_FILE_MISSING'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tour_package")).isEqualTo(1);
        assertThat(departures()).isEqualTo(before);
    }
}

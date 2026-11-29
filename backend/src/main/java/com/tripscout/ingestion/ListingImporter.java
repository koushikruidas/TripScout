package com.tripscout.ingestion;

import com.tripscout.normalisation.Normalised;
import com.tripscout.publication.Publisher;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Shared by sources where one page or file holds several tours: each tour is a "listing" with its own
 * document identity, version history and publication.
 */
@Component
class ListingImporter {
    private static final Logger log = LoggerFactory.getLogger(ListingImporter.class);

    /** @param raw what was read, as JSON; @param snapshot the source bytes it was read from */
    record Listing(String externalId, String sourceUrl, String name, Normalised data, String raw, byte[] snapshot, String extension) {}

    record Summary(int listings, int unchanged, int processed, int vanished, int departures) {}

    private final JdbcClient db;
    private final Publisher publisher;
    private final Clock clock;
    private final Path storage;
    private final int probationCount;

    ListingImporter(JdbcClient db, Publisher publisher, Clock clock,
                    @Value("${tripscout.storage-dir:../data/documents}") String storage,
                    @Value("${tripscout.rules.probation-count}") int probationCount) {
        this.db = db;
        this.publisher = publisher;
        this.clock = clock;
        this.storage = Path.of(storage);
        this.probationCount = probationCount;
    }

    UUID operator(String slug, String name) {
        return db.sql("INSERT INTO operator (id, slug, name) VALUES (?,?,?) ON CONFLICT (slug) DO UPDATE SET slug = excluded.slug RETURNING id")
                .params(UUID.randomUUID(), slug, name).query(UUID.class).single();
    }

    Summary importAll(UUID operatorId, String locator, String parser, List<Listing> listings) throws IOException {
        UUID sourceId = db.sql("INSERT INTO source (id, operator_id, type, locator, probation_remaining) VALUES (?,?,'WEBSITE',?,?) "
                        + "ON CONFLICT (type, locator) DO UPDATE SET updated_at = now() RETURNING id")
                .params(UUID.randomUUID(), operatorId, locator, probationCount).query(UUID.class).single();
        LocalDate today = LocalDate.now(clock);

        // A layout change would look like every date vanishing. Stop before touching anything.
        long listedBefore = db.sql("SELECT count(*) FROM tour_departure d JOIN package_variant v ON v.id = d.variant_id "
                        + "JOIN tour_package p ON p.id = v.package_id JOIN source_document sd ON sd.id = p.source_document_id "
                        + "WHERE sd.source_id = ? AND d.departure_date >= ? AND d.source_presence = 'CONFIRMED_IN_LATEST'")
                .params(sourceId, Date.valueOf(today)).query(Long.class).single();
        int departures = (int) listings.stream().flatMap(l -> l.data().departures().stream()).filter(d -> !d.date().isBefore(today)).count();
        boolean onlyOnRequest = !listings.isEmpty() && listings.stream().allMatch(x -> x.data().datesOnRequest());
        if ((departures == 0 && !onlyOnRequest) || departures * 2L < listedBefore) {
            throw new IOException("Only " + departures + " departures found where " + listedBefore + " are listed; the layout may have changed");
        }

        int unchanged = 0, processed = 0;
        for (var listing : listings) {
            String sha = sha256(listing.raw() + listing.data().toString());
            UUID documentId = db.sql("INSERT INTO source_document (id, source_id, external_id, name, url) VALUES (?,?,?,?,?) "
                            + "ON CONFLICT (source_id, external_id) DO UPDATE SET last_seen_at = now(), name = excluded.name RETURNING id")
                    .params(UUID.randomUUID(), sourceId, listing.externalId(), listing.name(), listing.sourceUrl()).query(UUID.class).single();
            String last = db.sql("SELECT v.sha256 FROM extracted_draft x JOIN source_document_version v ON v.id = x.document_version_id "
                    + "WHERE v.document_id = ? ORDER BY x.created_at DESC LIMIT 1").param(documentId).query(String.class).optional().orElse(null);
            // A listing held earlier (say, an unknown destination) has no tour yet: read it again even if unchanged.
            boolean listed = db.sql("SELECT count(*) FROM tour_package WHERE source_document_id = ?").param(documentId).query(Long.class).single() > 0;
            if (sha.equals(last) && listed) {
                unchanged++;
                continue;
            }
            Files.createDirectories(storage);
            Files.write(storage.resolve(sha + "." + listing.extension()), listing.snapshot());
            UUID versionId = db.sql("INSERT INTO source_document_version (id, document_id, sha256, size_bytes, page_count, storage_path) "
                            + "VALUES (?,?,?,?,1,?) ON CONFLICT (document_id, sha256) DO NOTHING RETURNING id")
                    .params(UUID.randomUUID(), documentId, sha, listing.snapshot().length, sha + "." + listing.extension())
                    .query(UUID.class).optional()
                    .orElseGet(() -> db.sql("SELECT id FROM source_document_version WHERE document_id = ? AND sha256 = ?")
                            .params(documentId, sha).query(UUID.class).single());
            var outcome = publisher.apply(new Publisher.Input(sourceId, operatorId, documentId, versionId, listing.data(), listing.raw(),
                    "parser", parser, "v1"));
            processed++;
            log.info("{} -> {} {}", listing.name(), outcome.decision(), outcome.reasons());
        }

        // Listings that disappeared: dates now offered by a sibling listing of the same page are withdrawn here.
        var seen = listings.stream().map(Listing::externalId).collect(Collectors.toSet());
        int vanished = 0;
        var registered = db.sql("SELECT id, external_id, url FROM source_document WHERE source_id = ?").param(sourceId).query().listOfRows();
        for (var doc : registered) {
            if (seen.contains((String) doc.get("external_id"))) continue;
            var elsewhere = listings.stream().filter(l -> l.sourceUrl().equals(doc.get("url")))
                    .flatMap(l -> l.data().departures().stream()).map(Normalised.Departure::date).toList();
            if (publisher.listingVanished((UUID) doc.get("id"), elsewhere)) vanished++;
        }
        return new Summary(listings.size(), unchanged, processed, vanished, departures);
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

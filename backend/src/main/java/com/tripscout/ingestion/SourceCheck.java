package com.tripscout.ingestion;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Looks for new versions of every registered brochure. Only checksums are compared, so an unchanged
 * file costs no download and no model call. Files nobody registered are reported, never ingested.
 */
@Service
public class SourceCheck {
    private static final Logger log = LoggerFactory.getLogger(SourceCheck.class);

    public record Summary(int unchanged, int processed, int missing, int newFiles, int failed) {}

    private record Registered(UUID documentId, String externalId, String name) {}

    private final JdbcClient db;
    private final Drive drive;
    private final IngestService ingest;

    private final KunduSpecialImporter kundu;
    private final DiscoverIndiaImporter discoverIndia;
    private final AnanyaSpecialImporter ananya;
    private final WebPages web;
    private final SweetHappyImporter sweetHappy;
    private final JatrikImporter jatrik;
    private final SamratImporter samrat;
    private final HimalayanYatraImporter himalayan;
    private final WonderVisionImporter wonderVision;
    private final RockyImporter rocky;
    private final KinghillsImporter kinghills;
    private final SouthernImporter southern;

    SourceCheck(JdbcClient db, Drive drive, IngestService ingest, KunduSpecialImporter kundu, WebPages web,
                DiscoverIndiaImporter discoverIndia, AnanyaSpecialImporter ananya, SweetHappyImporter sweetHappy, JatrikImporter jatrik, SamratImporter samrat, HimalayanYatraImporter himalayan, WonderVisionImporter wonderVision, RockyImporter rocky, KinghillsImporter kinghills, SouthernImporter southern) {
        this.kinghills = kinghills;
        this.southern = southern;
        this.rocky = rocky;
        this.wonderVision = wonderVision;
        this.samrat = samrat;
        this.himalayan = himalayan;
        this.jatrik = jatrik;
        this.sweetHappy = sweetHappy;
        this.ananya = ananya;
        this.discoverIndia = discoverIndia;
        this.kundu = kundu;
        this.web = web;
        this.db = db;
        this.drive = drive;
        this.ingest = ingest;
    }

    public Summary checkAll() {
        int unchanged = 0, processed = 0, missing = 0, newFiles = 0, failed = 0;
        var sources = db.sql("SELECT s.id, s.type, s.locator, o.name FROM source s JOIN operator o ON o.id = s.operator_id "
                + "WHERE s.type = 'GOOGLE_DRIVE_FOLDER' AND s.trust_mode IN ('PROBATION','ON')").query().listOfRows();
        for (var source : sources) {
            UUID sourceId = (UUID) source.get("id");
            String folder = (String) source.get("locator");
            List<Drive.RemoteFile> remote;
            try {
                remote = drive.list(folder);
            } catch (Exception e) {
                failed++;
                log.error("Folder {} could not be listed: {}", folder, e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:" + sourceId, "Folder could not be listed: " + e.getMessage());
                continue;
            }
            var registered = db.sql("SELECT id, external_id, name FROM source_document WHERE source_id = ?").param(sourceId)
                    .query((rs, i) -> new Registered(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).list();
            for (var doc : registered) {
                var file = remote.stream().filter(f -> f.id().equals(doc.externalId())).findFirst().orElse(null);
                if (file == null) {
                    // Published data stays as it is; a person decides what a vanished file means.
                    missing++;
                    review("SOURCE_FILE_MISSING", "S2", "missing:" + doc.documentId(), doc.name() + " is no longer in the folder");
                    continue;
                }
                try {
                    if (file.sha256() != null && file.sha256().equals(ingest.lastProcessedSha(doc.documentId()))) {
                        unchanged++;
                        confirmStillPublished(doc.documentId());
                        continue;
                    }
                    var result = ingest.ingest((String) source.get("name"), "GOOGLE_DRIVE_FOLDER", folder, drive.fetch(file.id()));
                    if (result.status().equals("NO_CHANGE")) {
                        unchanged++;
                        confirmStillPublished(doc.documentId());
                    } else {
                        processed++;
                        log.info("{} -> {} {}", result.document(), result.status(), result.reasons());
                    }
                } catch (Exception e) {
                    // No draft was written, so the next run tries again.
                    failed++;
                    log.error("{} -> FAILED: {}", doc.name(), e.getMessage());
                    review("EXTRACTION_FAILED", "S2", "failed:" + doc.documentId(), doc.name() + ": " + e.getMessage());
                }
            }
            // A file that has since been registered no longer needs its "new file" notice.
            registered.forEach(d -> db.sql("UPDATE review_item SET status = 'RESOLVED', updated_at = now() "
                    + "WHERE fingerprint = ? AND status = 'OPEN'").param("newfile:" + d.externalId()).update());
            for (var file : remote) {
                if (registered.stream().noneMatch(d -> d.externalId().equals(file.id()))) {
                    newFiles++;
                    review("NEW_FILE_IN_SOURCE", "S3", "newfile:" + file.id(), file.name() + " (file id " + file.id() + ")");
                }
            }
        }
        var websites = db.sql("SELECT locator FROM source WHERE type = 'WEBSITE' AND trust_mode IN ('PROBATION','ON')")
                .query(String.class).list();
        if (websites.contains(KunduSpecialSite.BASE)) {
            try {
                var result = kundu.run(web);
                unchanged += result.unchanged();
                processed += result.processed();
            } catch (Exception e) {
                failed++;
                log.error("Kundu Special import FAILED: {}", e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:kundu-special", "Website import failed: " + e.getMessage());
            }
        }
        if (websites.contains(DiscoverIndiaImporter.BASE)) {
            try {
                var result = discoverIndia.run(web);
                unchanged += result.unchanged();
                processed += result.processed();
            } catch (Exception e) {
                failed++;
                log.error("Discover India import FAILED: {}", e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:discover-india", "Programme import failed: " + e.getMessage());
            }
        }
        if (websites.contains(AnanyaSpecialImporter.BASE)) {
            try {
                var result = ananya.run(web);
                unchanged += result.unchanged();
                processed += result.processed();
            } catch (Exception e) {
                failed++;
                log.error("Ananya Special import FAILED: {}", e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:ananya-special", "Website import failed: " + e.getMessage());
            }
        }
        if (websites.contains(SweetHappyImporter.BASE)) {
            try {
                var result = sweetHappy.run(web);
                unchanged += result.unchanged();
                processed += result.processed();
            } catch (Exception e) {
                failed++;
                log.error("Sweet Happy Journey import FAILED: {}", e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:sweet-happy-journey", "Website import failed: " + e.getMessage());
            }
        }
        if (websites.contains(JatrikImporter.BASE)) {
            try {
                var result = jatrik.run(web);
                unchanged += result.unchanged();
                processed += result.processed();
            } catch (Exception e) {
                failed++;
                log.error("Jatrik import FAILED: {}", e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:jatrik", "Website import failed: " + e.getMessage());
            }
        }
        if (websites.contains(SamratImporter.BASE)) {
            try {
                var result = samrat.run(web);
                unchanged += result.unchanged();
                processed += result.processed();
            } catch (Exception e) {
                failed++;
                log.error("Samrat import FAILED: {}", e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:samrat", "Website import failed: " + e.getMessage());
            }
        }
        if (websites.contains(HimalayanYatraImporter.BASE)) {
            try {
                var result = himalayan.run(web);
                unchanged += result.unchanged();
                processed += result.processed();
            } catch (Exception e) {
                failed++;
                log.error("Himalayan Yatra import FAILED: {}", e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:himalayan-yatra", "Website import failed: " + e.getMessage());
            }
        }
        if (websites.contains(WonderVisionImporter.BASE)) {
            try {
                var result = wonderVision.run(web);
                unchanged += result.unchanged();
                processed += result.processed();
            } catch (Exception e) {
                failed++;
                log.error("Wonder Vision import FAILED: {}", e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:wonder-vision", "Website import failed: " + e.getMessage());
            }
        }
        if (websites.contains(RockyImporter.BASE)) {
            try {
                var result = rocky.run(web);
                unchanged += result.unchanged();
                processed += result.processed();
            } catch (Exception e) {
                failed++;
                log.error("Rocky import FAILED: {}", e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:rocky", "Website import failed: " + e.getMessage());
            }
        }
        if (websites.contains(KinghillsImporter.BASE)) {
            try {
                var result = kinghills.run(web);
                unchanged += result.unchanged();
                processed += result.processed();
            } catch (Exception e) {
                failed++;
                log.error("Kinghills import FAILED: {}", e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:kinghills", "Website import failed: " + e.getMessage());
            }
        }
        if (websites.contains(SouthernImporter.BASE)) {
            try {
                var result = southern.run(web);
                unchanged += result.unchanged();
                processed += result.processed();
            } catch (Exception e) {
                failed++;
                log.error("Southern Travels import FAILED: {}", e.getMessage());
                review("SOURCE_UNREACHABLE", "S1", "source:southern", "Website import failed: " + e.getMessage());
            }
        }
        var summary = new Summary(unchanged, processed, missing, newFiles, failed);
        log.info("Source check finished: {}", summary);
        return summary;
    }

    /** An unchanged brochure re-confirms what it still lists. */
    private void confirmStillPublished(UUID documentId) {
        db.sql("UPDATE tour_departure d SET last_verified_at = now() FROM package_variant v, tour_package p "
                + "WHERE d.variant_id = v.id AND v.package_id = p.id AND p.source_document_id = ? "
                + "AND d.source_presence = 'CONFIRMED_IN_LATEST'").param(documentId).update();
    }

    private void review(String kind, String severity, String fingerprint, String detail) {
        // One notice per subject: a dismissed or open item is not raised again every night.
        db.sql("INSERT INTO review_item (id, kind, severity, fingerprint, detail) SELECT ?,?,?,?,? "
                        + "WHERE NOT EXISTS (SELECT 1 FROM review_item WHERE fingerprint = ? AND status IN ('OPEN','DISMISSED'))")
                .params(UUID.randomUUID(), kind, severity, fingerprint, detail, fingerprint).update();
    }
}

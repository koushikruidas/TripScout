package com.tripscout.ingestion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tripscout.extraction.LlmExtractionClient;
import com.tripscout.extraction.PdfText;
import com.tripscout.extraction.RawExtraction;
import com.tripscout.normalisation.Normaliser;
import com.tripscout.publication.Publisher;
import com.tripscout.shared.Texts;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** One document: store -> parse -> extract -> normalise -> decide/publish. Idempotent on content hash. */
@Service
public class IngestService {
    public record Document(String externalId, String name, String url, byte[] bytes) {}

    public record Result(String document, String status, List<String> reasons, String slug) {}

    private final JdbcClient db;
    private final ObjectMapper json;
    private final LlmExtractionClient llm;
    private final Publisher publisher;
    private final Path storage;
    private final int probationCount;

    IngestService(JdbcClient db, ObjectMapper json, LlmExtractionClient llm, Publisher publisher,
                  @Value("${tripscout.storage-dir:../data/documents}") String storage,
                  @Value("${tripscout.rules.probation-count}") int probationCount) {
        this.db = db;
        this.json = json;
        this.llm = llm;
        this.publisher = publisher;
        this.storage = Path.of(storage);
        this.probationCount = probationCount;
    }

    public Result ingest(String operatorName, String sourceType, String locator, Document doc) throws IOException {
        UUID operatorId = db.sql("INSERT INTO operator (id, slug, name) VALUES (?,?,?) "
                        + "ON CONFLICT (slug) DO UPDATE SET slug = excluded.slug RETURNING id")
                .params(UUID.randomUUID(), Texts.slug(operatorName), operatorName).query(UUID.class).single();
        UUID sourceId = db.sql("INSERT INTO source (id, operator_id, type, locator, probation_remaining) VALUES (?,?,?,?,?) "
                        + "ON CONFLICT (type, locator) DO UPDATE SET updated_at = now() RETURNING id")
                .params(UUID.randomUUID(), operatorId, sourceType, locator, probationCount).query(UUID.class).single();
        UUID documentId = db.sql("INSERT INTO source_document (id, source_id, external_id, name, url) VALUES (?,?,?,?,?) "
                        + "ON CONFLICT (source_id, external_id) DO UPDATE SET last_seen_at = now(), name = excluded.name RETURNING id")
                .params(UUID.randomUUID(), sourceId, doc.externalId(), doc.name(), doc.url()).query(UUID.class).single();

        String sha = sha256(doc.bytes());
        if (sha.equals(lastProcessedSha(documentId))) {
            return new Result(doc.name(), "NO_CHANGE", List.of(), null);
        }
        // While a source is on probation, a published tour is not changed automatically; it is picked up once the source is ON.
        boolean deferred = db.sql("SELECT count(*) FROM tour_package p JOIN source s ON s.id = ? WHERE p.source_document_id = ? "
                        + "AND p.publication_status = 'PUBLISHED' AND s.trust_mode = 'PROBATION'")
                .params(sourceId, documentId).query(Long.class).single() > 0;
        if (deferred) return new Result(doc.name(), "DEFERRED_PROBATION", List.of(), null);

        List<String> pages = PdfText.pages(doc.bytes());
        Files.createDirectories(storage);
        Path stored = storage.resolve(sha + ".pdf");
        if (!Files.exists(stored)) Files.write(stored, doc.bytes());
        UUID versionId = db.sql("INSERT INTO source_document_version (id, document_id, sha256, size_bytes, page_count, storage_path) "
                        + "VALUES (?,?,?,?,?,?) ON CONFLICT (document_id, sha256) DO NOTHING RETURNING id")
                .params(UUID.randomUUID(), documentId, sha, doc.bytes().length, pages.size(), stored.getFileName().toString())
                .query(UUID.class).optional()
                .orElseGet(() -> db.sql("SELECT id FROM source_document_version WHERE document_id = ? AND sha256 = ?")
                        .params(documentId, sha).query(UUID.class).single());

        var response = llm.extract(doc.name(), pages); // slow; deliberately outside any transaction
        var raw = json.readValue(response.rawJson(), RawExtraction.class);
        var outcome = publisher.apply(new Publisher.Input(sourceId, operatorId, documentId, versionId,
                Normaliser.normalise(raw, pages, doc.name()), response.rawJson(), response.modelId(),
                LlmExtractionClient.PROMPT_VERSION, LlmExtractionClient.SCHEMA_VERSION));
        return new Result(doc.name(), outcome.decision().name(), outcome.reasons(), outcome.slug());
    }

    /**
     * Applies today's rules to a brochure that was already read: stored file, stored model output. No Drive or model call.
     */
    public Result reprocess(String documentName) throws IOException {
        var row = db.sql("""
                SELECT s.id AS source_id, s.operator_id, d.id AS document_id, v.id AS version_id, v.storage_path,
                       x.raw_output::text AS raw, x.model_id, x.prompt_version, x.schema_version
                FROM extracted_draft x JOIN source_document_version v ON v.id = x.document_version_id
                JOIN source_document d ON d.id = v.document_id JOIN source s ON s.id = d.source_id
                WHERE d.name = ? ORDER BY x.created_at DESC LIMIT 1""").param(documentName).query().listOfRows();
        if (row.isEmpty()) throw new IllegalArgumentException("No processed document named " + documentName);
        var r = row.getFirst();
        if (!((String) r.get("storage_path")).endsWith(".pdf")) throw new IllegalArgumentException("Only PDF documents can be reprocessed");
        List<String> pages = PdfText.pages(Files.readAllBytes(storage.resolve((String) r.get("storage_path"))));
        String rawJson = (String) r.get("raw");
        var outcome = publisher.apply(new Publisher.Input((UUID) r.get("source_id"), (UUID) r.get("operator_id"),
                (UUID) r.get("document_id"), (UUID) r.get("version_id"),
                Normaliser.normalise(json.readValue(rawJson, RawExtraction.class), pages, documentName),
                rawJson, (String) r.get("model_id"), (String) r.get("prompt_version"), (String) r.get("schema_version")));
        return new Result(documentName, outcome.decision().name(), outcome.reasons(), outcome.slug());
    }

    /** Content hash behind the most recent decision for this document, or null if never processed. */
    String lastProcessedSha(UUID documentId) {
        return db.sql("SELECT v.sha256 FROM extracted_draft x JOIN source_document_version v ON v.id = x.document_version_id "
                        + "WHERE v.document_id = ? ORDER BY x.created_at DESC LIMIT 1")
                .param(documentId).query(String.class).optional().orElse(null);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

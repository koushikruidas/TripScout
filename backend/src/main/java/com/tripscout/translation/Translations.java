package com.tripscout.translation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Bengali for published content. A translation is used only if it passes the number check; otherwise the
 * original text is shown. Dates and prices are never translated: they are formatted from data.
 */
@Service
public class Translations {
    private static final Logger log = LoggerFactory.getLogger(Translations.class);
    private static final int BATCH_CHARS = 4500;
    private static final int BATCH_ITEMS = 60;
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    public record Summary(int translated, int rejected, int remaining) {}

    private final JdbcClient db;
    private final ObjectProvider<TranslationClient> client;

    Translations(JdbcClient db, ObjectProvider<TranslationClient> client) {
        this.db = db;
        this.client = client;
    }

    /** Every piece of published English text a visitor can see. */
    private static final String PUBLISHED_TEXT = """
            SELECT t FROM (
              SELECT name AS t FROM tour_package WHERE publication_status = 'PUBLISHED'
              UNION SELECT d->>'description' FROM tour_package p, jsonb_array_elements(p.itinerary->'data') d WHERE p.publication_status = 'PUBLISHED'
              UNION SELECT d->>'nightStay' FROM tour_package p, jsonb_array_elements(p.itinerary->'data') d WHERE p.publication_status = 'PUBLISHED'
              UNION SELECT x FROM tour_package p, jsonb_array_elements_text(p.inclusions->'data') x WHERE p.publication_status = 'PUBLISHED'
              UNION SELECT x FROM tour_package p, jsonb_array_elements_text(p.exclusions->'data') x WHERE p.publication_status = 'PUBLISHED'
              UNION SELECT transport_note FROM fare_option WHERE publication_state = 'PUBLISHED'
              UNION SELECT o.name FROM operator o WHERE EXISTS
                    (SELECT 1 FROM tour_package p WHERE p.operator_id = o.id AND p.publication_status = 'PUBLISHED')
            ) s WHERE t ~ '[A-Za-z]' ORDER BY t
            """;

    /** Translates whatever is not translated yet. Rejected texts are tried once more on a later run. */
    public Summary translatePending() {
        var model = client.getIfAvailable();
        var known = new HashMap<String, String>();
        db.sql("SELECT source_hash, status FROM translation WHERE locale = 'bn'")
                .query(rs -> { known.put(rs.getString(1), rs.getString(2)); });
        var pending = db.sql(PUBLISHED_TEXT).query(String.class).list().stream()
                .filter(t -> !"ACTIVE".equals(known.get(hash(t)))).toList();
        if (model == null) return new Summary(0, 0, pending.size());

        int translated = 0, rejected = 0, done = 0;
        for (var batch : batches(pending)) {
            List<String> results;
            try {
                results = model.toBengali(batch);
            } catch (RuntimeException e) {
                log.error("Translation batch failed: {}", e.getMessage());
                continue; // still pending, so a later run tries again
            }
            for (int i = 0; i < batch.size(); i++) {
                String source = batch.get(i);
                String bengali = results.get(i);
                if (bengali == null) continue;
                boolean ok = numbersPreserved(source, bengali);
                db.sql("INSERT INTO translation (locale, source_hash, source_text, text, status, model_id) VALUES ('bn',?,?,?,?,?) "
                                + "ON CONFLICT (locale, source_hash) DO UPDATE SET text = excluded.text, status = excluded.status, "
                                + "model_id = excluded.model_id, updated_at = now()")
                        .params(hash(source), source, bengali, ok ? "ACTIVE" : "FAILED_CHECK", model.modelId()).update();
                if (ok) translated++;
                else rejected++;
            }
            done += batch.size();
            log.info("Translated {} of {} texts", done, pending.size());
        }
        return new Summary(translated, rejected, pending.size() - translated - rejected);
    }

    /** Source text to Bengali, for the given texts that have an accepted translation. */
    public Map<String, String> bengali(List<String> texts) {
        var byHash = new HashMap<String, String>();
        for (String t : texts) if (t != null) byHash.put(hash(t), t);
        var result = new HashMap<String, String>();
        if (byHash.isEmpty()) return result;
        db.sql("SELECT source_hash, text FROM translation WHERE locale = 'bn' AND status = 'ACTIVE' AND source_hash IN (:hashes)")
                .param("hashes", new ArrayList<>(byHash.keySet()))
                .query(rs -> { result.put(byHash.get(rs.getString(1)), rs.getString(2)); });
        return result;
    }

    /** Every number in the source must still be there, however its digits are written. */
    static boolean numbersPreserved(String source, String translated) {
        // Brochures sometimes split a number with stray spaces ("17. 4 0 Hrs."), so the closed-up reading is accepted too.
        // A digit typed in the middle of a word ("picni9c") is a typing slip, not a number the reader needs.
        String clean = source.replaceAll("(?<=[a-z])\\d(?=[a-z])", "");
        return containsNumbers(translated, clean)
                || containsNumbers(translated, clean.replaceAll("(?<=\\d[.:]?) (?=\\d)", ""));
    }

    private static boolean containsNumbers(String translated, String source) {
        var left = numbers(translated);
        for (String n : numbers(source)) {
            if (!left.remove(n)) return false;
        }
        return true;
    }

    private static List<String> numbers(String text) {
        var ascii = new StringBuilder(text.length());
        text.codePoints().forEach(c -> ascii.appendCodePoint(c >= 0x9E6 && c <= 0x9EF ? '0' + (c - 0x9E6) : c));
        // "1,800" and "1800" are the same number; so are "08" and "8".
        String joined = ascii.toString().replaceAll("(?<=\\d),(?=\\d)", "");
        return new ArrayList<>(NUMBER.matcher(joined).results().map(m -> m.group().replaceFirst("^0+(?=\\d)", "")).toList());
    }

    private static List<List<String>> batches(List<String> texts) {
        var batches = new ArrayList<List<String>>();
        var batch = new ArrayList<String>();
        int size = 0;
        for (String t : texts) {
            if (!batch.isEmpty() && (size + t.length() > BATCH_CHARS || batch.size() >= BATCH_ITEMS)) {
                batches.add(batch);
                batch = new ArrayList<>();
                size = 0;
            }
            batch.add(t);
            size += t.length();
        }
        if (!batch.isEmpty()) batches.add(batch);
        return batches;
    }

    private static String hash(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

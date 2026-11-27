package com.tripscout.extraction;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Replays a recorded response (<dir>/<name>.result.json). Quotes are still verified against the real PDF text. */
@Component
@ConditionalOnProperty(name = "tripscout.llm.provider", havingValue = "replay")
class ReplayExtractionClient implements LlmExtractionClient {
    private final ObjectMapper json;
    private final Path dir;

    ReplayExtractionClient(ObjectMapper json, @Value("${tripscout.llm.replay-dir}") String dir) {
        this.json = json;
        this.dir = Path.of(dir);
    }

    @Override
    public Result extract(String documentName, List<String> pages) {
        try {
            var node = json.readTree(dir.resolve(documentName.replaceAll("(?i)\\.pdf$", "") + ".result.json").toFile());
            return new Result(json.writeValueAsString(node.get("structured_output")), "replay", null, null, 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

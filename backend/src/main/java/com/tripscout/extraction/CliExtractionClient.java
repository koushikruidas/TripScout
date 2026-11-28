package com.tripscout.extraction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Uses the local Claude Code CLI, for hand-run development only (see docs/m0/poc-extraction.md).
 * Runs in an empty directory with no tools, MCP servers, settings or session history.
 */
@Component
@ConditionalOnProperty(name = "tripscout.llm.provider", havingValue = "cli")
class CliExtractionClient implements LlmExtractionClient {
    private final ObjectMapper json;
    private final String model;
    private final int timeoutSeconds;

    CliExtractionClient(ObjectMapper json, @Value("${tripscout.llm.model}") String model,
                        @Value("${tripscout.llm.timeout-seconds}") int timeoutSeconds) {
        this.json = json;
        this.model = model;
        this.timeoutSeconds = timeoutSeconds;
    }

    @Override
    public Result extract(String documentName, List<String> pages) {
        Path dir = null;
        try {
            dir = Files.createTempDirectory("tripscout-llm");
            Path in = Files.writeString(dir.resolve("input.txt"), LlmExtractionClient.document(pages));
            Path out = dir.resolve("out.json");
            long start = System.nanoTime();
            var builder = new ProcessBuilder("claude", "-p", "--model", model, "--tools", "",
                    "--strict-mcp-config", "--setting-sources", "", "--disable-slash-commands", "--no-session-persistence",
                    "--system-prompt", resource("extraction/system-prompt-v1.txt"),
                    "--json-schema", resource("extraction/schema-v0.json"), "--output-format", "json")
                    .directory(dir.toFile()).redirectInput(in.toFile()).redirectOutput(out.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD);
            // The model process has no use for application secrets.
            builder.environment().keySet().removeIf(k -> k.startsWith("TRIPSCOUT_") || k.equals("GOOGLE_DRIVE_API_KEY") || k.equals("GOOGLE_PLACES_API_KEY"));
            Process process = builder.start();
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("LLM call timed out after " + timeoutSeconds + " s");
            }
            JsonNode response = json.readTree(out.toFile());
            if (process.exitValue() != 0 || response.path("is_error").asBoolean(true) || !response.has("structured_output")) {
                throw new IllegalStateException("LLM call failed: " + response.path("subtype").asText("unknown"));
            }
            return new Result(json.writeValueAsString(response.get("structured_output")), model,
                    response.path("usage").path("input_tokens").asInt() + response.path("usage").path("cache_creation_input_tokens").asInt(),
                    response.path("usage").path("output_tokens").asInt(), (System.nanoTime() - start) / 1_000_000);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        } finally {
            if (dir != null) {
                for (String f : List.of("input.txt", "out.json")) dir.resolve(f).toFile().delete();
                dir.toFile().delete();
            }
        }
    }

    private static String resource(String path) throws IOException {
        return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
    }
}

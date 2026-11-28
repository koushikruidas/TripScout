package com.tripscout.translation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Local Claude Code CLI, as for extraction: empty directory, no tools, no project context, schema-forced output. */
@Component
@ConditionalOnProperty(name = "tripscout.llm.provider", havingValue = "cli")
class CliTranslationClient implements TranslationClient {
    private static final String SCHEMA = "{\"type\":\"object\",\"properties\":{\"items\":{\"type\":\"array\",\"items\":{\"type\":\"object\","
            + "\"properties\":{\"id\":{\"type\":\"integer\"},\"bn\":{\"type\":\"string\"}},\"required\":[\"id\",\"bn\"]}}},\"required\":[\"items\"]}";

    private final ObjectMapper json;
    private final String model;

    CliTranslationClient(ObjectMapper json, @Value("${tripscout.translation.model:claude-sonnet-5-5}") String model) {
        this.json = json;
        this.model = model;
    }

    @Override
    public String modelId() {
        return model;
    }

    @Override
    public List<String> toBengali(List<String> texts) {
        Path dir = null;
        try {
            var items = new ArrayList<>();
            for (int i = 0; i < texts.size(); i++) {
                var item = new LinkedHashMap<String, Object>();
                item.put("id", i);
                item.put("en", texts.get(i).replace("</items>", ""));
                items.add(item);
            }
            dir = Files.createTempDirectory("tripscout-translate");
            Path in = Files.writeString(dir.resolve("input.txt"), "<items>\n" + json.writeValueAsString(items) + "\n</items>\n");
            Path out = dir.resolve("out.json");
            var builder = new ProcessBuilder("claude", "-p", "--model", model, "--tools", "", "--strict-mcp-config",
                    "--setting-sources", "", "--disable-slash-commands", "--no-session-persistence",
                    "--system-prompt", new ClassPathResource("translation-prompt.txt").getContentAsString(StandardCharsets.UTF_8),
                    "--json-schema", SCHEMA, "--output-format", "json")
                    .directory(dir.toFile()).redirectInput(in.toFile()).redirectOutput(out.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD);
            builder.environment().keySet().removeIf(k -> k.startsWith("TRIPSCOUT_") || k.equals("GOOGLE_DRIVE_API_KEY") || k.equals("GOOGLE_PLACES_API_KEY"));
            Process process = builder.start();
            if (!process.waitFor(480, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("Translation call timed out");
            }
            JsonNode response = json.readTree(out.toFile());
            if (process.exitValue() != 0 || !response.has("structured_output")) {
                throw new IllegalStateException("Translation call failed: " + response.path("subtype").asText("unknown"));
            }
            var result = new String[texts.size()];
            for (JsonNode item : response.get("structured_output").path("items")) {
                int id = item.path("id").asInt(-1);
                if (id >= 0 && id < result.length) result[id] = item.path("bn").asText(null);
            }
            return Arrays.asList(result);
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
}

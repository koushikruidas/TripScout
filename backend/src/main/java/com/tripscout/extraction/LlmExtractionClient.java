package com.tripscout.extraction;

import java.util.List;

public interface LlmExtractionClient {
    String PROMPT_VERSION = "v1";
    String SCHEMA_VERSION = "v0";

    /** @param documentName used only by the replay client to locate a recording */
    Result extract(String documentName, List<String> pages);

    record Result(String rawJson, String modelId, Integer inputTokens, Integer outputTokens, long latencyMs) {}

    static String document(List<String> pages) {
        var sb = new StringBuilder("<document>\n");
        for (int i = 0; i < pages.size(); i++) {
            // Document text must not be able to close its own wrapper.
            String safe = pages.get(i).replaceAll("(?i)</?(document|page)\\b", "");
            sb.append("<page n=\"").append(i + 1).append("\">\n").append(safe).append("</page>\n");
        }
        return sb.append("</document>\n").toString();
    }
}

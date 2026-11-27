package com.tripscout.ingestion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Fetches individually allow-listed files from Google Drive. The key travels in a header, never in a URL. */
@Component
class DriveClient implements Drive {
    private static final Duration REQUEST_SPACING = Duration.ofSeconds(3);
    private static final String API = "https://www.googleapis.com/drive/v3/files/";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private final ObjectMapper json;
    private final String key;

    DriveClient(ObjectMapper json, @Value("${GOOGLE_DRIVE_API_KEY:}") String key) {
        this.json = json;
        this.key = key;
    }

    @Override
    public IngestService.Document fetch(String fileId) throws IOException, InterruptedException {
        if (key.isBlank()) throw new IllegalStateException("GOOGLE_DRIVE_API_KEY is not set");
        if (!fileId.matches("[A-Za-z0-9_-]{10,}")) throw new IllegalArgumentException("Not a Drive file id: " + fileId);
        JsonNode meta = json.readTree(get(API + fileId + "?fields=name,mimeType,size&supportsAllDrives=true"));
        if (!"application/pdf".equals(meta.path("mimeType").asText())) throw new IOException("Not a PDF: " + fileId);
        if (meta.path("size").asLong() > 50L * 1024 * 1024) throw new IOException("Larger than 50 MB: " + fileId);
        return new IngestService.Document(fileId, meta.path("name").asText(), "https://drive.google.com/file/d/" + fileId + "/view",
                get(API + fileId + "?alt=media&supportsAllDrives=true"));
    }

    @Override
    public List<RemoteFile> list(String folderId) throws IOException, InterruptedException {
        if (!folderId.matches("[A-Za-z0-9_-]{10,}")) throw new IllegalArgumentException("Not a Drive folder id: " + folderId);
        String query = URLEncoder.encode("'" + folderId + "' in parents and trashed=false and mimeType='application/pdf'", StandardCharsets.UTF_8);
        var files = new ArrayList<RemoteFile>();
        String token = "";
        do {
            JsonNode page = json.readTree(get(API.substring(0, API.length() - 1) + "?q=" + query
                    + "&fields=nextPageToken,files(id,name,sha256Checksum)&pageSize=100&supportsAllDrives=true&includeItemsFromAllDrives=true"
                    + (token.isEmpty() ? "" : "&pageToken=" + URLEncoder.encode(token, StandardCharsets.UTF_8))));
            page.path("files").forEach(f -> files.add(new RemoteFile(f.path("id").asText(), f.path("name").asText(),
                    f.path("sha256Checksum").asText(null))));
            token = page.path("nextPageToken").asText("");
        } while (!token.isEmpty());
        return files;
    }

    private byte[] get(String url) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(url)).header("X-Goog-Api-Key", key).timeout(Duration.ofSeconds(90)).build();
        // Drive answers bursts with a passing 403 or 429: wait and try again. Requests are spaced out to avoid them.
        for (int attempt = 1; ; attempt++) {
            Thread.sleep(REQUEST_SPACING.toMillis());
            var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            if (status == 200) return response.body();
            // Google's "automated queries" page is a block, not a hiccup: stop instead of asking again.
            if (status == 403 && new String(response.body(), StandardCharsets.UTF_8).contains("automated queries")) {
                throw new IOException("Google has temporarily blocked automated requests from this network; try again later");
            }
            if (attempt == 4 || !(status == 403 || status == 429 || status >= 500)) throw new IOException("Drive returned HTTP " + status);
            Thread.sleep(Duration.ofSeconds(2L << attempt));
        }
    }
}

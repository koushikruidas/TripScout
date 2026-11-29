package com.tripscout.ingestion;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Slow, identified, HTTPS-only fetching from an allow-list of operator hosts (also guards against SSRF). */
@Component
class HttpWebPages implements WebPages {
    private static final Set<String> HOSTS = Set.of("kunduspecial.co.in", "discoverindiatourism.co.in", "ananyaspecial.com", "sweethappyjourney.com", "www.jatriktravel.com", "samrattravels.co.in", "www.himalayan-yatra.com", "wondervision.in", "rockytourandtravels.com", "www.kinghillstravels.com", "www.southerntravelsindia.com");
    private static final Duration SPACING = Duration.ofSeconds(3);
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build(); // no redirects

    @Override
    public String get(String url) throws IOException, InterruptedException {
        return new String(bytes(url), StandardCharsets.UTF_8);
    }

    @Override
    public synchronized byte[] bytes(String url) throws IOException, InterruptedException {
        URI uri = URI.create(url);
        if (!"https".equals(uri.getScheme()) || !HOSTS.contains(uri.getHost())) throw new IOException("Host not allowed: " + url);
        Thread.sleep(SPACING.toMillis());
        var request = HttpRequest.newBuilder(uri).header("User-Agent", "TripScoutBot/0.1").timeout(Duration.ofSeconds(30)).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode() + " for " + url);
        if (response.body().length > MAX_BYTES) throw new IOException("Page too large: " + url);
        return response.body();
    }
}

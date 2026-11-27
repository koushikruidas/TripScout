package com.tripscout.ingestion;

import java.io.IOException;

/** Fetches one named page. Implementations never follow links on their own. */
public interface WebPages {
    String get(String url) throws IOException, InterruptedException;

    default byte[] bytes(String url) throws IOException, InterruptedException {
        throw new IOException("Binary downloads are not supported here: " + url);
    }
}

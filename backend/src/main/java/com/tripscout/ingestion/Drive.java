package com.tripscout.ingestion;

import java.io.IOException;
import java.util.List;

/** What the pipeline needs from Google Drive. */
public interface Drive {
    /** @param sha256 Drive's checksum of the content, may be null */
    record RemoteFile(String id, String name, String sha256) {}

    IngestService.Document fetch(String fileId) throws IOException, InterruptedException;

    /** All PDFs directly in the folder. */
    List<RemoteFile> list(String folderId) throws IOException, InterruptedException;
}

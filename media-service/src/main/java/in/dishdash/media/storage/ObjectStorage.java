package in.dishdash.media.storage;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/** Where files live: Amazon S3 (or anything compatible) in production, a folder in development. */
public interface ObjectStorage {
    /** The client MUST send exactly these headers with the file. */
    record UploadTarget(String url, String method, Map<String, String> headers, Instant expiresAt) {}

    record Stored(long size, String contentType) {}

    record SignedUrl(String url, Instant expiresAt) {}

    /**
     * A short-lived address the client sends the file to directly; the API never carries the bytes. {@code baseUrl} is how
     * the client reached the API (the development storage points back at it).
     */
    UploadTarget createUploadTarget(String key, String contentType, int sizeBytes, String baseUrl);

    Optional<Stored> head(String key);

    byte[] readStart(String key, int bytes);

    void delete(String key);

    String publicUrl(String key, String baseUrl);

    /** A short-lived address to VIEW one private file. */
    SignedUrl createDownloadUrl(String key, String baseUrl, int ttlSeconds);
}

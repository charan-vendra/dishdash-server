package in.dishdash.media.storage;

import in.dishdash.common.crypto.Hashes;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * DEVELOPMENT ONLY: files in a folder on this machine, received at a signed address on the API itself. Not for production
 * data.
 */
public class LocalObjectStorage implements ObjectStorage {
    private static final Duration UPLOAD_VALID = Duration.ofMinutes(10);

    private final Path root;
    private final String secret;
    private final Clock clock;

    public LocalObjectStorage(Path root, String secret, Clock clock) {
        this.root = root.toAbsolutePath().normalize();
        this.secret = secret;
        this.clock = clock;
    }

    private String sign(String key, long size, String type, long exp) {
        return Hashes.hmacHex(secret, "%s|%d|%s|%d".formatted(key, size, type, exp));
    }

    private boolean valid(String key, long size, String type, Long exp, String sig) {
        return key != null
                && type != null
                && exp != null
                && Hashes.safeEquals(sign(key, size, type, exp), sig)
                && exp >= clock.millis();
    }

    @Override
    public UploadTarget createUploadTarget(String key, String contentType, int sizeBytes, String baseUrl) {
        Instant exp = clock.instant().plus(UPLOAD_VALID);
        String url = UriComponentsBuilder.fromUriString(baseUrl + "/api/v1/uploads/local")
                .queryParam("key", "{key}")
                .queryParam("size", sizeBytes)
                .queryParam("type", "{type}")
                .queryParam("exp", exp.toEpochMilli())
                .queryParam("sig", sign(key, sizeBytes, contentType, exp.toEpochMilli()))
                .encode()
                .buildAndExpand(key, contentType)
                .toUriString();
        return new UploadTarget(url, "PUT", Map.of("Content-Type", contentType), exp);
    }

    public boolean mayStore(String key, long size, String type, Long exp, String sig) {
        return valid(key, size, type, exp, sig);
    }

    @Override
    public SignedUrl createDownloadUrl(String key, String baseUrl, int ttlSeconds) {
        Instant exp = clock.instant().plusSeconds(ttlSeconds);
        String url = UriComponentsBuilder.fromUriString(baseUrl + "/api/v1/uploads/local/file")
                .queryParam("key", "{key}")
                .queryParam("exp", exp.toEpochMilli())
                .queryParam("sig", sign(key, 0, "download", exp.toEpochMilli()))
                .encode()
                .buildAndExpand(key)
                .toUriString();
        return new SignedUrl(url, exp);
    }

    public boolean mayDownload(String key, Long exp, String sig) {
        return valid(key, 0, "download", exp, sig);
    }

    /** Never leaves the upload folder, whatever the key says. */
    private Path pathFor(String key) {
        Path p = root.resolve(key).normalize();
        if (!p.startsWith(root) || p.equals(root)) throw new IllegalArgumentException("Invalid storage key");
        return p;
    }

    public Optional<Path> file(String key) {
        Path p = pathFor(key);
        return Files.isRegularFile(p) ? Optional.of(p) : Optional.empty();
    }

    public void store(String key, byte[] data) {
        try {
            Path p = pathFor(key);
            Files.createDirectories(p.getParent());
            Files.write(p, data);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Optional<Stored> head(String key) {
        return file(key).map(p -> {
            try {
                return new Stored(Files.size(p), null);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    @Override
    public byte[] readStart(String key, int bytes) {
        try (InputStream in = Files.newInputStream(pathFor(key))) {
            return in.readNBytes(bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(pathFor(key));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String publicUrl(String key, String baseUrl) {
        return baseUrl + "/files/" + key;
    }
}

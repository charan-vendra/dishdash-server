package in.dishdash.media.storage;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * Amazon S3, or anything that speaks its protocol. An upload address is signed for one exact key, content type AND length,
 * so the storage itself refuses a different file than the one declared.
 */
@RequiredArgsConstructor
public class S3ObjectStorage implements ObjectStorage {
    private static final Duration UPLOAD_VALID = Duration.ofMinutes(10);

    private final S3Client client;
    private final S3Presigner presigner;
    private final String bucket;
    private final String publicBaseUrl;
    private final Clock clock;

    @Override
    public UploadTarget createUploadTarget(String key, String contentType, int sizeBytes, String baseUrl) {
        String url = presigner
                .presignPutObject(r -> r.signatureDuration(UPLOAD_VALID)
                        .putObjectRequest(p -> p.bucket(bucket)
                                .key(key)
                                .contentType(contentType)
                                .contentLength((long) sizeBytes)))
                .url()
                .toString();
        return new UploadTarget(
                url, "PUT", Map.of("Content-Type", contentType), clock.instant().plus(UPLOAD_VALID));
    }

    @Override
    public Optional<Stored> head(String key) {
        try {
            HeadObjectResponse r = client.headObject(q -> q.bucket(bucket).key(key));
            return Optional.of(new Stored(r.contentLength(), r.contentType()));
        } catch (S3Exception e) {
            if (e.statusCode() == 404) return Optional.empty();
            throw e;
        }
    }

    @Override
    public byte[] readStart(String key, int bytes) {
        return client.getObjectAsBytes(q -> q.bucket(bucket).key(key).range("bytes=0-" + (bytes - 1)))
                .asByteArray();
    }

    @Override
    public void delete(String key) {
        client.deleteObject(q -> q.bucket(bucket).key(key));
    }

    @Override
    public String publicUrl(String key, String baseUrl) {
        return publicBaseUrl + "/" + key;
    }

    @Override
    public SignedUrl createDownloadUrl(String key, String baseUrl, int ttlSeconds) {
        Duration valid = Duration.ofSeconds(ttlSeconds);
        String url = presigner
                .presignGetObject(r -> r.signatureDuration(valid)
                        .getObjectRequest(g -> g.bucket(bucket).key(key).responseContentDisposition("inline")))
                .url()
                .toString();
        return new SignedUrl(url, clock.instant().plus(valid));
    }
}

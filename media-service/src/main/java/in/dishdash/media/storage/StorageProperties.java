package in.dishdash.media.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("dishdash.storage")
public record StorageProperties(
        Provider provider,
        String uploadDir,
        String signingSecret,
        String bucket,
        String region,
        String endpoint,
        String accessKeyId,
        String secretAccessKey,
        boolean forcePathStyle,
        String publicBaseUrl) {
    public enum Provider {
        DEV,
        S3
    }
}

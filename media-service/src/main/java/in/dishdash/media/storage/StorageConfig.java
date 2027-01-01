package in.dishdash.media.storage;

import static in.dishdash.common.config.DishDashProperties.require;

import in.dishdash.common.config.DishDashProperties;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
public class StorageConfig {

    @Bean
    @ConditionalOnProperty(name = "dishdash.storage.provider", havingValue = "dev", matchIfMissing = true)
    LocalObjectStorage localStorage(StorageProperties p, DishDashProperties app, Clock clock) {
        app.refuseDevInProduction("STORAGE_PROVIDER", "dev");
        return new LocalObjectStorage(Path.of(p.uploadDir()), p.signingSecret(), clock);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "dishdash.storage.provider", havingValue = "s3")
    static class S3 {
        @Bean
        S3Client s3Client(StorageProperties p) {
            return client(p);
        }

        @Bean
        S3ObjectStorage s3Storage(StorageProperties p, DishDashProperties app, S3Client client, Clock clock) {
            String because = "STORAGE_PROVIDER=s3";
            require("S3_BUCKET", p.bucket(), because);
            String base = require("S3_PUBLIC_BASE_URL", p.publicBaseUrl(), because);
            if (app.isProduction() && !base.startsWith("https://"))
                throw new IllegalStateException("S3_PUBLIC_BASE_URL must be https:// in production");
            return new S3ObjectStorage(client, presigner(p, client), p.bucket(), base.replaceAll("/+$", ""), clock);
        }
    }

    /** Keys only when they were given (R2, MinIO). On AWS the pod's own role is used, so there is no key to leak. */
    private static AwsCredentialsProvider credentials(StorageProperties p) {
        if (blank(p.accessKeyId()) != blank(p.secretAccessKey()))
            throw new IllegalStateException("Set both S3_ACCESS_KEY_ID and S3_SECRET_ACCESS_KEY, or neither");
        return blank(p.accessKeyId())
                ? DefaultCredentialsProvider.builder().build()
                : StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(p.accessKeyId(), p.secretAccessKey()));
    }

    static S3Client client(StorageProperties p) {
        var b = S3Client.builder()
                .region(Region.of(p.region()))
                .credentialsProvider(credentials(p))
                .forcePathStyle(p.forcePathStyle())
                // Phones send the plain file, so no checksum header may become part of the signed address.
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED);
        if (!blank(p.endpoint())) b.endpointOverride(URI.create(p.endpoint()));
        return b.build();
    }

    static S3Presigner presigner(StorageProperties p, S3Client client) {
        var b = S3Presigner.builder()
                .region(Region.of(p.region()))
                .credentialsProvider(credentials(p))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(p.forcePathStyle())
                        .build())
                .s3Client(client);
        if (!blank(p.endpoint())) b.endpointOverride(URI.create(p.endpoint()));
        return b.build();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}

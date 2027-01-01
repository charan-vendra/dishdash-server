package in.dishdash.media.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;

/** Nothing here talks to S3: signing is done locally. */
class S3ObjectStorageTest {
    private static final StorageProperties AWS = new StorageProperties(
            StorageProperties.Provider.S3, "x", "x", "dishdash-files", "ap-south-1", "", "AKIDEXAMPLE",
            "secretexample", false, "https://files.example.com");

    private static S3ObjectStorage storage(StorageProperties p, S3Client client) {
        return new S3ObjectStorage(
                client,
                StorageConfig.presigner(p, StorageConfig.client(p)),
                p.bucket(),
                p.publicBaseUrl(),
                Clock.systemUTC());
    }

    private final S3Client client = mock(S3Client.class);
    private final S3ObjectStorage s3 = storage(AWS, client);

    private static MultiValueMap<String, String> query(String url) {
        return UriComponentsBuilder.fromUriString(url).build().getQueryParams();
    }

    @Test
    void anUploadAddressIsForOneKeyTypeAndLength() {
        var t = s3.createUploadTarget("menu-image/u1/abc.jpg", "image/jpeg", 245_000, "ignored");
        assertThat(URI.create(t.url()).getHost()).isEqualTo("dishdash-files.s3.ap-south-1.amazonaws.com");
        assertThat(URI.create(t.url()).getPath()).isEqualTo("/menu-image/u1/abc.jpg");
        assertThat(query(t.url()).getFirst("X-Amz-SignedHeaders").replace("%3B", ";").split(";"))
                .containsExactlyInAnyOrder("content-length", "content-type", "host");
        assertThat(query(t.url()).getFirst("X-Amz-Signature")).matches("^[0-9a-f]{64}$");
        assertThat(t.method()).isEqualTo("PUT");
        assertThat(t.headers()).isEqualTo(Map.of("Content-Type", "image/jpeg"));
        assertThat(t.expiresAt()).isAfter(Instant.now());
        assertThat(t.url()).doesNotContain("secretexample");
    }

    @Test
    void aDownloadAddressExpires() {
        var d = s3.createDownloadUrl("partner-document/u1/abc.pdf", "ignored", 120);
        assertThat(query(d.url()).getFirst("X-Amz-Expires")).isEqualTo("120");
        assertThat(query(d.url()).get("response-content-disposition")).isEqualTo(List.of("inline"));
        assertThat(d.expiresAt()).isBefore(Instant.now().plusSeconds(121));
    }

    @Test
    void worksWithOtherProviders() {
        var r2 = new StorageProperties(
                StorageProperties.Provider.S3, "x", "x", "b", "auto", "https://acct.r2.cloudflarestorage.com", "k",
                "s", true, "https://files.example.com");
        assertThat(storage(r2, client).createUploadTarget("menu-image/a.png", "image/png", 5, "").url())
                .startsWith("https://acct.r2.cloudflarestorage.com/b/menu-image/a.png?");
        assertThat(s3.publicUrl("menu-image/a.png", "ignored")).isEqualTo("https://files.example.com/menu-image/a.png");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aMissingFileIsEmptyAndOtherErrorsAreErrors() {
        doReturn(HeadObjectResponse.builder().contentLength(10L).contentType("image/png").build())
                .when(client)
                .headObject(any(Consumer.class));
        assertThat(s3.head("k")).contains(new ObjectStorage.Stored(10, "image/png"));
        doThrow(S3Exception.builder().statusCode(404).message("nf").build())
                .when(client)
                .headObject(any(Consumer.class));
        assertThat(s3.head("k")).isEmpty();
        doThrow(S3Exception.builder().statusCode(403).message("denied").build())
                .when(client)
                .headObject(any(Consumer.class));
        assertThatThrownBy(() -> s3.head("k")).hasMessageContaining("denied");
    }
}

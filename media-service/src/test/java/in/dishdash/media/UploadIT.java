package in.dishdash.media;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.ServiceTest;
import in.dishdash.common.testing.TestAuth;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

@Import(TestAuth.class)
class UploadIT extends ServiceTest {
    private static final byte[] PNG = Arrays.copyOf(PurposeTest.PNG, 100);

    @TempDir
    static Path dir;

    @DynamicPropertySource
    static void folder(DynamicPropertyRegistry r) {
        r.add("dishdash.storage.upload-dir", dir::toString);
    }

    @Autowired
    UploadService uploads;

    final UUID owner = UUID.randomUUID();
    final String token = TestAuth.token(owner, UserType.RESTAURANT_STAFF);

    Api.Response create(String token, String purpose, String type, int size) {
        return api.as(token)
                .post("/api/v1/uploads", body("purpose", purpose, "contentType", type, "sizeBytes", size));
    }

    JsonNode create(int size) {
        return create(token, "menu-image", "image/png", size).expect(201).json();
    }

    Api.Response put(JsonNode made, String type, byte[] bytes) {
        return put(URI.create(made.path("upload").path("url").asString()).toString(), type, bytes);
    }

    Api.Response put(String url, String type, byte[] bytes) {
        return api.with("Content-Type", type).send(HttpMethod.PUT, url, bytes);
    }

    Api.Response complete(String token, JsonNode made) {
        return api.as(token).post("/api/v1/uploads/" + made.path("id").asString() + "/complete");
    }

    @Test
    void uploadsAPhotoAndServesIt() {
        JsonNode made = create(PNG.length);
        assertThat(made.path("maxBytes").asInt()).isEqualTo(5 * 1024 * 1024);
        assertThat(made.path("upload").path("method").asString()).isEqualTo("PUT");
        assertThat(made.path("upload").path("headers").path("Content-Type").asString()).isEqualTo("image/png");
        put(made, "image/png", PNG).expect(204);
        String url = complete(token, made).expect(200).json().path("url").asString();
        assertThat(url).matches("^http://localhost/files/menu-image/.+\\.png$");
        Api.Response file = api.get(url).expect(200);
        assertThat(file.raw().getContentAsByteArray()).isEqualTo(PNG);
        assertThat(file.raw().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(file.raw().getContentType()).isEqualTo("image/png");
        complete(token, made).expect(200);
    }

    @Test
    void linksUseTheAddressTheClientUsed() {
        JsonNode made = api.as(token)
                .with("X-Forwarded-Host", "10.0.2.2:3000")
                .with("X-Forwarded-Proto", "http")
                .post("/api/v1/uploads", body("purpose", "menu-image", "contentType", "image/png", "sizeBytes", 5))
                .expect(201)
                .json();
        assertThat(made.path("upload").path("url").asString())
                .startsWith("http://10.0.2.2:3000/api/v1/uploads/local?");
    }

    @Test
    void checksWhoWhatAndHowBig() {
        create(TestAuth.token(owner, UserType.CUSTOMER), "menu-image", "image/png", 5)
                .expect(403, "UPLOAD_NOT_ALLOWED");
        create(token, "secrets", "image/png", 5).expect(400, "UNKNOWN_UPLOAD_PURPOSE");
        create(token, "menu-image", "application/pdf", 5).expect(400, "UNSUPPORTED_FILE_TYPE");
        create(token, "menu-image", "text/html", 5).expect(400, "VALIDATION_ERROR");
        create(token, "menu-image", "image/png", 5 * 1024 * 1024 + 1).expect(400, "FILE_TOO_LARGE");
        create(token, "menu-image", "image/png", 0).expect(400, "VALIDATION_ERROR");
        api.post("/api/v1/uploads", body()).expect(401);
    }

    @Test
    void limitsUnfinishedUploads() {
        for (int i = 0; i < 20; i++) create(5);
        create(token, "menu-image", "image/png", 5).expect(429, "TOO_MANY_PENDING_UPLOADS");
    }

    @Test
    void refusesFilesThatAreNotWhatWasDeclared() {
        JsonNode made = create(PNG.length);
        complete(token, made).expect(409, "UPLOAD_NOT_RECEIVED");
        put(made, "image/png", Arrays.copyOf(PNG, 200)).expect(400, "UPLOAD_SIZE_MISMATCH");
        put(made, "image/jpeg", PNG).expect(400, "UPLOAD_CONTENT_MISMATCH");

        byte[] fake = Arrays.copyOf("<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8), PNG.length);
        put(made, "image/png", fake).expect(204);
        complete(token, made).expect(400, "UPLOAD_CONTENT_MISMATCH");
        assertThat(count("uploads.uploads")).isZero();
        api.get("/files/menu-image/" + owner + "/" + made.path("id").asString() + ".png").expect(404);
    }

    @Test
    void hidesOtherPeoplesUploads() {
        JsonNode made = create(PNG.length);
        put(made, "image/png", PNG).expect(204);
        String other = TestAuth.token(UUID.randomUUID(), UserType.RESTAURANT_STAFF);
        complete(other, made).expect(404, "UPLOAD_NOT_FOUND");
        api.as(other)
                .post("/api/v1/uploads/" + UUID.randomUUID() + "/complete")
                .expect(404, "UPLOAD_NOT_FOUND");
    }

    @Test
    void uploadAddressesCannotBeForgedOrKept() {
        JsonNode made = create(PNG.length);
        String url = made.path("upload").path("url").asString();
        put(url.replace("size=100", "size=5000000"), "image/png", PNG).expect(403, "INVALID_UPLOAD_ADDRESS");
        put(url.replace("key=menu-image", "key=..%2F..%2Fmenu-image"), "image/png", PNG).expect(403);
        put("/api/v1/uploads/local", "image/png", PNG).expect(403);
        clock.advance(Duration.ofMinutes(11));
        put(url, "image/png", PNG).expect(403);
    }

    @Test
    void privateFilesNeedAShortLivedAddress() {
        UUID partner = UUID.randomUUID();
        String t = TestAuth.token(partner, UserType.DELIVERY_PARTNER);
        byte[] pdf = "%PDF-1.7 hello".getBytes(StandardCharsets.UTF_8);
        JsonNode made = create(t, "partner-document", "application/pdf", pdf.length).expect(201).json();
        String id = made.path("id").asString();
        String ready = "/internal/uploads/" + id + "/ready?purpose=partner-document&ownerUserId=";
        api.internal().get(ready + partner).expect(404, "UPLOAD_NOT_FOUND");
        put(made, "application/pdf", pdf).expect(204);
        assertThat(complete(t, made).expect(200).json().path("url").isNull()).isTrue();
        api.get("/files/partner-document/" + partner + "/" + id + ".pdf").expect(404);

        api.internal().get(ready + partner).expect(200);
        api.internal().get(ready + owner).expect(404);
        api.as(t).get(ready + partner).expect(401);

        String view = api.internal()
                .get("/internal/uploads/" + id + "/view-url?ttlSeconds=120&baseUrl=http://localhost")
                .expect(200)
                .json()
                .path("url")
                .asString();
        Api.Response file = api.get(view).expect(200);
        assertThat(file.raw().getContentAsByteArray()).isEqualTo(pdf);
        assertThat(file.raw().getHeader("Cache-Control")).isEqualTo("private, no-store");
        api.get(view.replace(".pdf", ".png")).expect(403, "INVALID_DOWNLOAD_ADDRESS");
        clock.advance(Duration.ofSeconds(121));
        api.get(view).expect(403);

        api.internal().delete("/internal/uploads/" + id).expect(204);
        assertThat(count("uploads.uploads")).isZero();
    }

    @Test
    void cleansUpWhatNobodyFinished() {
        JsonNode done = create(PNG.length);
        put(done, "image/png", PNG).expect(204);
        complete(token, done).expect(200);
        JsonNode abandoned = create(PNG.length);
        put(abandoned, "image/png", PNG).expect(204);
        clock.advance(Duration.ofHours(25));
        uploads.purgeStale();
        assertThat(count("uploads.uploads")).isEqualTo(1);
        api.get("/files/menu-image/" + owner + "/" + abandoned.path("id").asString() + ".png").expect(404);
    }
}

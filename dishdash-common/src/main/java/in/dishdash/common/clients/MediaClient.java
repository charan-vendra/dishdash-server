package in.dishdash.common.clients;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.UUID;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/** Files. The caller decides WHO may see a file; media-service only checks ownership and hands out addresses. */
@FeignClient(name = "media-service", contextId = "media")
public interface MediaClient {
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReadyUpload(UUID id, String contentType, int sizeBytes) {}

    record ViewUrl(String url, Instant expiresAt) {}

    /** The upload must be this user's own, finished, and made for this purpose; otherwise 404 UPLOAD_NOT_FOUND. */
    @GetMapping("/internal/uploads/{id}/ready")
    ReadyUpload assertReady(
            @PathVariable("id") UUID id,
            @RequestParam("ownerUserId") UUID ownerUserId,
            @RequestParam("purpose") String purpose);

    @GetMapping("/internal/uploads/{id}/view-url")
    ViewUrl viewUrl(
            @PathVariable("id") UUID id,
            @RequestParam("baseUrl") String baseUrl,
            @RequestParam("ttlSeconds") int ttlSeconds);

    @DeleteMapping("/internal/uploads/{id}")
    void remove(@PathVariable("id") UUID id);
}

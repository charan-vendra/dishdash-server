package in.dishdash.media;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.clients.MediaClient.ReadyUpload;
import in.dishdash.common.clients.MediaClient.ViewUrl;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequiredArgsConstructor
public class UploadController {
    record Create(
            @NotNull String purpose,
            @NotNull
                    @Pattern(
                            regexp = "image/jpeg|image/png|image/webp|application/pdf",
                            message =
                                    "must be one of the following values: image/jpeg, image/png, image/webp, application/pdf")
                    String contentType,
            @NotNull @Min(1) @Max(50 * 1024 * 1024) Integer sizeBytes) {}

    private final UploadService uploads;

    /** Ask for an address, PUT the file there, then call complete. */
    @PostMapping("/api/v1/uploads")
    @ResponseStatus(HttpStatus.CREATED)
    UploadService.Created create(AuthenticatedUser user, @Valid @RequestBody Create dto) {
        return uploads.create(user, dto.purpose, dto.contentType, dto.sizeBytes, baseUrl());
    }

    @PostMapping("/api/v1/uploads/{id}/complete")
    UploadService.Completed complete(AuthenticatedUser user, @PathVariable UUID id) {
        return uploads.complete(user.id(), id, baseUrl());
    }

    /** The address the client used to reach us, so development file links work from an emulator as well as a browser. */
    private static String baseUrl() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
    }

    // For the other services: see MediaClient.

    @GetMapping("/internal/uploads/{id}/ready")
    ReadyUpload ready(@PathVariable UUID id, @RequestParam UUID ownerUserId, @RequestParam String purpose) {
        return uploads.assertReady(id, ownerUserId, purpose);
    }

    @GetMapping("/internal/uploads/{id}/view-url")
    ViewUrl viewUrl(@PathVariable UUID id, @RequestParam String baseUrl, @RequestParam int ttlSeconds) {
        return uploads.viewUrl(id, baseUrl, ttlSeconds);
    }

    @DeleteMapping("/internal/uploads/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID id) {
        uploads.remove(id);
    }
}

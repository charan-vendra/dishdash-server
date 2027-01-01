package in.dishdash.media;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.clients.MediaClient.ReadyUpload;
import in.dishdash.common.clients.MediaClient.ViewUrl;
import in.dishdash.common.error.AppException;
import in.dishdash.common.time.Times;
import in.dishdash.media.storage.ObjectStorage;
import in.dishdash.media.storage.ObjectStorage.SignedUrl;
import in.dishdash.media.storage.ObjectStorage.Stored;
import in.dishdash.media.storage.ObjectStorage.UploadTarget;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class UploadService {
    private static final int MAX_PENDING_PER_USER = 20;
    /** An upload nobody finished is cleaned up after this long. */
    private static final Duration STALE_AFTER = Duration.ofHours(24);

    private final UploadRepository uploads;
    private final ObjectStorage storage;
    private final Clock clock;

    public record Created(UUID id, UploadTarget upload, int maxBytes) {}

    public record Completed(UUID id, String url) {}

    /**
     * Hands out a short-lived address to send ONE file to. The rules (who, what type, how big) are checked here, before any
     * byte is sent; the file itself is checked again when the client says it is done.
     */
    public Created create(AuthenticatedUser user, String purposeKey, String contentType, int size, String baseUrl) {
        Purpose p = Purpose.of(purposeKey)
                .orElseThrow(() -> AppException.badRequest(
                        "UNKNOWN_UPLOAD_PURPOSE", "That kind of upload is not available"));
        if (p.getUserType() != user.type())
            throw AppException.forbidden("UPLOAD_NOT_ALLOWED", "This account cannot upload that");
        if (!p.getContentTypes().contains(contentType))
            throw AppException.badRequest("UNSUPPORTED_FILE_TYPE", "This file type is not allowed");
        if (size < 1 || size > p.maxBytes())
            throw AppException.badRequest(
                    "FILE_TOO_LARGE", "Files can be at most %d MB".formatted(p.getMaxMegabytes()));
        if (uploads.countByOwnerUserIdAndStatus(user.id(), Upload.Status.PENDING) >= MAX_PENDING_PER_USER)
            throw AppException.tooManyRequests(
                    "TOO_MANY_PENDING_UPLOADS", "Finish or wait for your earlier uploads first");
        Upload up = uploads.save(new Upload(user.id(), p, contentType, size));
        return new Created(
                up.getId(), storage.createUploadTarget(up.getObjectKey(), contentType, size, baseUrl), p.maxBytes());
    }

    /**
     * The client says the file is there. Look at what really is: it must exist, be exactly the declared size, and START
     * like the declared type. A file that fails is deleted. The same 404 for "missing" and "not yours".
     */
    public Completed complete(UUID userId, UUID id, String baseUrl) {
        Upload up = uploads.findById(id)
                .filter(u -> u.getOwnerUserId().equals(userId))
                .orElseThrow(UploadService::notFound);
        // Private files never get a permanent address.
        String url = Purpose.isPublicKey(up.getObjectKey()) ? storage.publicUrl(up.getObjectKey(), baseUrl) : null;
        if (up.isReady()) return new Completed(id, url);

        Stored stored = storage.head(up.getObjectKey())
                .orElseThrow(() -> AppException.conflict("UPLOAD_NOT_RECEIVED", "The file has not arrived yet"));
        if (stored.size() != up.getSizeBytes())
            throw reject(up, "UPLOAD_SIZE_MISMATCH", "The file is not the size you said it was");
        boolean otherType = stored.contentType() != null && !stored.contentType().equals(up.getContentType());
        if (otherType || !Purpose.matches(up.getContentType(), storage.readStart(up.getObjectKey(), 16)))
            throw reject(up, "UPLOAD_CONTENT_MISMATCH", "The file is not the type you said it was");
        uploads.markReady(id, Times.now(clock));
        return new Completed(id, url);
    }

    private AppException reject(Upload up, String code, String message) {
        remove(up.getId());
        return AppException.badRequest(code, message);
    }

    /** The same 404 for "missing", "not yours" and "wrong kind". */
    public ReadyUpload assertReady(UUID id, UUID userId, String purpose) {
        return uploads.findById(id)
                .filter(u -> u.getOwnerUserId().equals(userId)
                        && u.getPurpose().equals(purpose)
                        && u.isReady())
                .map(u -> new ReadyUpload(u.getId(), u.getContentType(), u.getSizeBytes()))
                .orElseThrow(UploadService::notFound);
    }

    /** NO permission check here: the service that owns the document decides who may see it and asks only for them. */
    public ViewUrl viewUrl(UUID id, String baseUrl, int ttlSeconds) {
        Upload up = uploads.findById(id).filter(Upload::isReady).orElseThrow(UploadService::notFound);
        SignedUrl s = storage.createDownloadUrl(up.getObjectKey(), baseUrl, ttlSeconds);
        return new ViewUrl(s.url(), s.expiresAt());
    }

    /** Deletes a file that was replaced or is no longer needed. */
    public void remove(UUID id) {
        uploads.findById(id).ifPresent(up -> {
            try {
                storage.delete(up.getObjectKey());
            } catch (RuntimeException e) {
                log.warn("Could not delete the file of upload {}: {}", id, e.getMessage());
            }
            uploads.remove(id);
        });
    }

    /** Removes uploads nobody finished, and any file that did arrive for them. */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT2M")
    @SchedulerLock(name = "uploads.purge-stale", lockAtLeastFor = "PT1M")
    public void purgeStale() {
        List<Upload> stale = uploads.findTop200ByStatusAndCreatedAtBeforeOrderByCreatedAt(
                Upload.Status.PENDING, clock.instant().minus(STALE_AFTER));
        for (Upload u : stale) {
            try {
                storage.delete(u.getObjectKey());
                uploads.remove(u.getId());
            } catch (RuntimeException e) {
                log.warn("Could not clean up upload {}: {}", u.getId(), e.getMessage());
            }
        }
    }

    private static AppException notFound() {
        return AppException.notFound("UPLOAD_NOT_FOUND", "Upload not found");
    }
}

package in.dishdash.media.storage;

import in.dishdash.common.error.AppException;
import in.dishdash.media.Purpose;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * DEVELOPMENT ONLY: receives and serves files for the folder storage. With a real storage every route here is a 404. The
 * addresses are signed by the server, so only a file that we handed out an address for can be stored or seen.
 */
@RestController
@RequiredArgsConstructor
public class LocalStorageController {
    private final ObjectProvider<LocalObjectStorage> storage;

    private LocalObjectStorage local() {
        LocalObjectStorage s = storage.getIfAvailable();
        if (s == null) throw notFound();
        return s;
    }

    @PutMapping("/api/v1/uploads/local")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void receive(
            @RequestParam(required = false) String key,
            @RequestParam(required = false, defaultValue = "-1") int size,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Long exp,
            @RequestParam(required = false) String sig,
            HttpServletRequest req)
            throws IOException {
        LocalObjectStorage local = local();
        if (!local.mayStore(key, size, type, exp, sig))
            throw AppException.forbidden(
                    "INVALID_UPLOAD_ADDRESS", "This upload address is not valid or has expired");
        byte[] body = req.getInputStream().readNBytes(size + 1);
        if (body.length != size)
            throw AppException.badRequest(
                    "UPLOAD_SIZE_MISMATCH", "The file is not the size that was declared");
        String sent = req.getContentType() == null ? "" : req.getContentType().split(";")[0].trim();
        if (!sent.equals(type))
            throw AppException.badRequest(
                    "UPLOAD_CONTENT_MISMATCH", "The file is not the type that was declared");
        local.store(key, body);
    }

    @GetMapping("/api/v1/uploads/local/file")
    ResponseEntity<Resource> download(
            @RequestParam(required = false) String key,
            @RequestParam(required = false) Long exp,
            @RequestParam(required = false) String sig) {
        LocalObjectStorage local = local();
        if (!local.mayDownload(key, exp, sig))
            throw AppException.forbidden(
                    "INVALID_DOWNLOAD_ADDRESS", "This address is not valid or has expired");
        return serve(local, key, "private, no-store");
    }

    /** Public files. A private one is never served from here, whatever its path. */
    @GetMapping("/files/{*path}")
    ResponseEntity<Resource> publicFile(@PathVariable String path) {
        LocalObjectStorage local = local();
        String key = path.replaceFirst("^/+", "");
        if (List.of(key.split("/")).contains("..") || !Purpose.isPublicKey(key)) throw notFound();
        return serve(local, key, CacheControl.empty().cachePublic().getHeaderValue());
    }

    private static ResponseEntity<Resource> serve(LocalObjectStorage local, String key, String cache) {
        Resource file = local.file(key).map(FileSystemResource::new).orElseThrow(LocalStorageController::notFound);
        return ResponseEntity.ok()
                .contentType(MediaTypeFactory.getMediaType(key).orElseThrow(LocalStorageController::notFound))
                .header("X-Content-Type-Options", "nosniff")
                .header("Cache-Control", cache)
                .header("Content-Disposition", "inline")
                .header("Cross-Origin-Resource-Policy", "cross-origin") // menu photos are shown by other origins
                .body(file);
    }

    private static AppException notFound() {
        return AppException.notFound("NOT_FOUND", "Not found");
    }
}

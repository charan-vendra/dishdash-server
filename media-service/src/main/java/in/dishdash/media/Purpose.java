package in.dishdash.media;

import in.dishdash.common.auth.UserType;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * What may be uploaded, by whom, how big, and as what. Add a purpose here to allow a new kind of file.
 *
 * <p>Public files get a permanent address anyone can open (menu photos). Private ones never do: they can only be viewed
 * through a short-lived signed address that the service owning the document hands to somebody allowed to see it.
 */
@Getter
@RequiredArgsConstructor
public enum Purpose {
    MENU_IMAGE("menu-image", UserType.RESTAURANT_STAFF, true, 5, Set.of("image/jpeg", "image/png", "image/webp")),
    /** Identity and vehicle papers of delivery partners, reviewed by admins. */
    PARTNER_DOCUMENT(
            "partner-document",
            UserType.DELIVERY_PARTNER,
            false,
            8,
            Set.of("image/jpeg", "image/png", "image/webp", "application/pdf"));

    static final Map<String, String> EXTENSION =
            Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp", "application/pdf", "pdf");

    private final String key;
    private final UserType userType;
    private final boolean isPublic;
    private final int maxMegabytes;
    private final Set<String> contentTypes;

    public int maxBytes() {
        return maxMegabytes * 1024 * 1024;
    }

    public static Optional<Purpose> of(String key) {
        return Arrays.stream(values()).filter(p -> p.key.equals(key)).findFirst();
    }

    /** Object keys start with the purpose, so this says whether a stored file may ever be served publicly. */
    public static boolean isPublicKey(String objectKey) {
        int slash = objectKey.indexOf('/');
        return slash > 0 && of(objectKey.substring(0, slash)).filter(Purpose::isPublic).isPresent();
    }

    /** Does the start of the file really look like what the client claimed it is? */
    public static boolean matches(String contentType, byte[] head) {
        return switch (contentType) {
            case "image/jpeg" -> at(head, 0, 0xff, 0xd8, 0xff);
            case "image/png" -> at(head, 0, 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a);
            case "image/webp" -> at(head, 0, 'R', 'I', 'F', 'F') && at(head, 8, 'W', 'E', 'B', 'P');
            case "application/pdf" -> at(head, 0, '%', 'P', 'D', 'F', '-');
            default -> false;
        };
    }

    private static boolean at(byte[] head, int from, int... expected) {
        if (head.length < from + expected.length) return false;
        for (int i = 0; i < expected.length; i++) if ((head[from + i] & 0xff) != expected[i]) return false;
        return true;
    }
}

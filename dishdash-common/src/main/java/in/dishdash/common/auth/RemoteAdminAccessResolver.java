package in.dishdash.common.auth;

import lombok.RequiredArgsConstructor;
import in.dishdash.common.clients.IdentityClient;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Asks identity-service, remembering the answer for 10 seconds. If identity cannot be reached, access is refused. */
@RequiredArgsConstructor
public class RemoteAdminAccessResolver implements AdminAccessResolver {
    private static final long CACHE_MS = 10_000;

    private record Entry(long at, AdminAccess access) {}

    private final ConcurrentHashMap<UUID, Entry> cache = new ConcurrentHashMap<>();
    private final IdentityClient identity;
    private final Clock clock;


    @Override
    public AdminAccess get(UUID userId) {
        long now = clock.millis();
        Entry hit = cache.get(userId);
        if (hit != null && now - hit.at < CACHE_MS) return hit.access;
        AdminAccess access = identity.adminAccess(userId);
        cache.put(userId, new Entry(now, access));
        return access;
    }
}

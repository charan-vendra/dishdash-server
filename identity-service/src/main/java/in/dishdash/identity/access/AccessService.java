package in.dishdash.identity.access;

import in.dishdash.common.auth.AdminAccess;
import in.dishdash.common.auth.AdminAccessResolver;
import in.dishdash.common.auth.UserType;
import in.dishdash.identity.user.UserRepository;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** An admin's CURRENT status and permissions, remembered for ten seconds at most. */
@Service
@RequiredArgsConstructor
public class AccessService implements AdminAccessResolver {
    private static final long CACHE_MS = 10_000;

    private record Entry(long at, AdminAccess access) {}

    private final Map<UUID, Entry> cache = new ConcurrentHashMap<>();
    private final UserRepository users;
    private final Clock clock;

    @Override
    public AdminAccess get(UUID userId) {
        long now = clock.millis();
        Entry hit = cache.get(userId);
        if (hit != null && now - hit.at < CACHE_MS) return hit.access;
        AdminAccess access = load(userId);
        cache.put(userId, new Entry(now, access));
        return access;
    }

    /** For the other services, which each remember the answer themselves. */
    public AdminAccess load(UUID userId) {
        return users.findByIdAndType(userId, UserType.ADMIN)
                .map(u -> new AdminAccess(u.isActive(), Set.copyOf(users.permissionKeys(userId))))
                .orElse(new AdminAccess(false, Set.of()));
    }

    public void invalidate(UUID userId) {
        cache.remove(userId);
    }
}

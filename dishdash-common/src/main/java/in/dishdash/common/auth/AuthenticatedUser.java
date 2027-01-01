package in.dishdash.common.auth;

import java.util.UUID;

/** Who is calling. {@code sessionId} is the refresh-token family, which identifies the login session. */
public record AuthenticatedUser(UUID id, UserType type, UUID sessionId) {}

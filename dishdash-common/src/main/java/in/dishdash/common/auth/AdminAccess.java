package in.dishdash.common.auth;

import java.util.Set;

/** An admin's current status and permissions. */
public record AdminAccess(boolean active, Set<String> permissions) {}

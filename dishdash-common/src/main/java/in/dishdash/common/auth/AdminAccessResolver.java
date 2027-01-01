package in.dishdash.common.auth;

import java.util.UUID;

/** Looked up live, so a suspended admin loses access within seconds and not when their access token expires. */
public interface AdminAccessResolver {
    AdminAccess get(UUID userId);
}

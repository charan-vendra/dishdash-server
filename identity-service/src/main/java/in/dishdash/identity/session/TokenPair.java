package in.dishdash.identity.session;

import com.fasterxml.jackson.annotation.JsonInclude;
import in.dishdash.common.auth.UserType;
import java.util.UUID;

public record TokenPair(
        String accessToken,
        String refreshToken,
        String tokenType,
        int expiresIn,
        User user,
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean isNewUser) {

    public record User(UUID id, UserType type, String name) {}

    public TokenPair newUser(boolean isNew) {
        return new TokenPair(accessToken, refreshToken, tokenType, expiresIn, user, isNew);
    }

    @Override
    public String toString() {
        return "TokenPair[redacted]";
    }
}

package in.dishdash.identity.user;

import in.dishdash.common.clients.IdentityClient.UserSummary;
import in.dishdash.common.error.AppException;
import in.dishdash.common.web.DbErrors;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserService {
    private final UserRepository users;

    public UserSummary summary(UUID id) {
        return users.findById(id)
                .map(u -> new UserSummary(
                        u.getId(),
                        u.getType(),
                        u.getName(),
                        u.getPhone(),
                        u.getEmail(),
                        u.isActive(),
                        u.isTotpEnabled()))
                .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "User not found"));
    }

    /** Name is required; email is optional and unique per account type. */
    public UserSummary updateProfile(UUID id, String name, String email) {
        try {
            users.updateProfile(id, name.trim(), email == null ? null : normalizeEmail(email));
        } catch (DataIntegrityViolationException e) {
            if (!DbErrors.isUniqueViolation(e)) throw e;
            throw AppException.conflict("EMAIL_IN_USE", "That email address is already in use");
        }
        return summary(id);
    }

    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}

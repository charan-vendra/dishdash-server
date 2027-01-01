package in.dishdash.common.clients;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import in.dishdash.common.auth.AdminAccess;
import in.dishdash.common.auth.UserType;
import java.util.UUID;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "identity-service", contextId = "identity")
public interface IdentityClient {
    @JsonIgnoreProperties(ignoreUnknown = true)
    record UserSummary(
            UUID id, UserType type, String name, String phone, String email, boolean active, boolean totpEnabled) {}

    @GetMapping("/internal/users/{id}/admin-access")
    AdminAccess adminAccess(@PathVariable("id") UUID id);

    @GetMapping("/internal/users/{id}")
    UserSummary user(@PathVariable("id") UUID id);
}

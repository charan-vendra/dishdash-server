package in.dishdash.notification.push;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.auth.UserTypes;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/devices")
@UserTypes({UserType.CUSTOMER, UserType.RESTAURANT_STAFF, UserType.DELIVERY_PARTNER})
@RequiredArgsConstructor
public class DeviceController {
    enum Platform {
        android,
        ios
    }

    /** The language notifications are written in. */
    enum Locale {
        en,
        te
    }

    record Register(@NotNull @Size(max = 255) String token, @NotNull Platform platform, @NotNull Locale locale) {}

    record Unregister(@NotNull @Size(max = 255) String token) {}

    private final PushService push;

    /** Safe to repeat on every app start. */
    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void register(AuthenticatedUser user, @Valid @RequestBody Register dto) {
        push.register(user, dto.token, dto.platform.name(), dto.locale.name());
    }

    @PostMapping("/unregister")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unregister(AuthenticatedUser user, @Valid @RequestBody Unregister dto) {
        push.unregister(user.id(), dto.token);
    }
}

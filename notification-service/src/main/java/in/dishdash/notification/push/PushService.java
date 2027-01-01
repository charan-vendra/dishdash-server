package in.dishdash.notification.push;

import in.dishdash.common.Ids;
import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.error.AppException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class PushService {
    private static final Map<UserType, String> APP_FOR = Map.of(
            UserType.CUSTOMER, "customer",
            UserType.RESTAURANT_STAFF, "restaurant",
            UserType.DELIVERY_PARTNER, "delivery");
    private static final Pattern EXPO_TOKEN = Pattern.compile("^Expo(nent)?PushToken\\[[^\\]\\s]{4,200}]$");

    private final DeviceTokenRepository devices;
    private final PushSender sender;

    /** The app a phone belongs to follows from the account type, never from what the client says. */
    public void register(AuthenticatedUser user, String token, String platform, String locale) {
        String app = APP_FOR.get(user.type());
        if (app == null)
            throw AppException.forbidden(
                    "PUSH_NOT_AVAILABLE", "This account type does not receive push notifications");
        if (!EXPO_TOKEN.matcher(token).matches())
            throw AppException.badRequest("INVALID_PUSH_TOKEN", "That is not a valid push token");
        devices.upsert(Ids.next(), user.id(), app, token, platform, locale);
    }

    public void unregister(UUID userId, String token) {
        devices.remove(userId, token);
    }

    /**
     * Tells these users something, in each phone's own language. Best effort: a notification must never hold up anything
     * else, so failures are logged and swallowed. Dead tokens are switched off.
     */
    public void notify(Collection<UUID> userIds, Message message, Map<String, ?> params, Map<String, String> data) {
        try {
            Set<UUID> ids = userIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
            if (ids.isEmpty()) return;
            Map<String, List<DeviceToken>> byApp = devices.findByUserIdInAndDisabledAtIsNull(ids).stream()
                    .collect(Collectors.groupingBy(DeviceToken::getAppKind));
            List<String> dead = new ArrayList<>();
            byApp.forEach((app, phones) -> {
                List<PushSender.Push> batch = phones.stream()
                        .map(d -> {
                            Message.Text t = message.render(d.getLocale(), params);
                            return new PushSender.Push(d.getToken(), t.title(), t.body(), data);
                        })
                        .toList();
                List<PushSender.Result> results = sender.send(app, batch);
                for (int i = 0; i < results.size(); i++) {
                    PushSender.Result r = results.get(i);
                    if (r.invalidToken()) dead.add(batch.get(i).token());
                    else if (!r.ok()) log.warn("Push to one {} device failed: {}", app, r.error());
                }
            });
            if (!dead.isEmpty()) devices.disable(dead);
        } catch (RuntimeException e) {
            log.error("Could not send {} notifications: {}", message, e.getMessage());
        }
    }
}

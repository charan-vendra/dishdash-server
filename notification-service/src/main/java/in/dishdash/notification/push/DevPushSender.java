package in.dishdash.notification.push;

import java.util.List;
import lombok.extern.slf4j.Slf4j;

/** Development and staging: logs what would be sent. Nothing leaves this process. */
@Slf4j
public class DevPushSender implements PushSender {
    @Override
    public List<Result> send(String appKind, List<Push> messages) {
        messages.forEach(m -> log.warn("[DEV PUSH] {}: {} - {}", appKind, m.title(), m.body()));
        return messages.stream().map(m -> Result.OK).toList();
    }
}

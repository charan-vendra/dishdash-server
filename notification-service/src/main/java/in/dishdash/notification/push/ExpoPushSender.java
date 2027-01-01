package in.dishdash.notification.push;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/**
 * Expo's push service. A ticket of "ok" means Expo accepted the message, not that the phone got it. Receipts are not
 * checked yet: the only dead-token signal we act on is DeviceNotRegistered in the ticket.
 */
@Slf4j
@RequiredArgsConstructor
public class ExpoPushSender implements PushSender {
    /** Expo accepts at most 100 messages per request. */
    private static final int BATCH = 100;

    private final RestClient http;
    private final String url;
    private final String accessToken;

    @Override
    public List<Result> send(String appKind, List<Push> messages) {
        List<Result> out = new ArrayList<>();
        for (int i = 0; i < messages.size(); i += BATCH)
            out.addAll(sendBatch(messages.subList(i, Math.min(messages.size(), i + BATCH))));
        return out;
    }

    private List<Result> sendBatch(List<Push> batch) {
        JsonNode tickets;
        try {
            JsonNode body = http.post()
                    .uri(url)
                    .headers(h -> {
                        if (accessToken != null && !accessToken.isBlank()) h.setBearerAuth(accessToken);
                    })
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(batch.stream()
                            .map(m -> Map.of(
                                    "to", m.token(),
                                    "title", m.title(),
                                    "body", m.body(),
                                    "data", m.data(),
                                    "sound", "default",
                                    "priority", "high",
                                    // The apps create this Android channel: the loud, heads-up one for orders.
                                    "channelId", "orders"))
                            .toList())
                    .retrieve()
                    .body(JsonNode.class);
            tickets = body == null ? null : body.path("data");
        } catch (RestClientResponseException e) {
            log.error("Expo push answered HTTP {}", e.getStatusCode().value());
            return failed(batch, "HTTP " + e.getStatusCode().value());
        } catch (RestClientException e) {
            log.error("Expo push request failed: {}", e.getMessage());
            return failed(batch, "Request failed");
        }
        List<Result> out = new ArrayList<>();
        for (int i = 0; i < batch.size(); i++) {
            JsonNode t = tickets == null ? null : tickets.get(i);
            if (t == null) {
                out.add(Result.failed("No ticket returned"));
            } else if ("ok".equals(t.path("status").asString(""))) {
                out.add(Result.OK);
            } else {
                String code = t.path("details").path("error").asString("");
                out.add(new Result(
                        false,
                        "DeviceNotRegistered".equals(code),
                        code.isEmpty() ? t.path("message").asString("No ticket returned") : code));
            }
        }
        return out;
    }

    private static List<Result> failed(List<Push> batch, String error) {
        return batch.stream().map(m -> Result.failed(error)).toList();
    }
}

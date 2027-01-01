package in.dishdash.notification.message;

import in.dishdash.common.error.AppException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * MSG91's Send OTP API, using the DLT-approved template (which must contain ##OTP##). Not yet run against MSG91.
 *
 * <p>MSG91 can answer HTTP 200 with {@code type: "error"}, so the body is checked too. The code is never logged: failures
 * mention only MSG91's own text.
 */
@Slf4j
@RequiredArgsConstructor
public class Msg91SmsSender implements SmsSender {
    private final RestClient http;
    private final String url;
    private final String authKey;
    private final String templateId;

    @Override
    public void sendOtp(String phone, String code, int ttlMinutes) {
        ResponseEntity<String> res;
        try {
            res = http.post()
                    .uri(UriComponentsBuilder.fromUriString(url)
                            .queryParam("template_id", "{t}")
                            .queryParam("mobile", "{m}") // international number without the "+"
                            .queryParam("otp", "{o}")
                            .queryParam("otp_expiry", "{e}")
                            .build(templateId, phone.replaceFirst("^\\+", ""), code, ttlMinutes))
                    .header("authkey", authKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .onStatus(s -> true, (q, r) -> {})
                    .toEntity(String.class);
        } catch (RestClientException e) {
            // Not the message: it may contain the address, and the address contains the code.
            log.error("MSG91 request failed: {}", e.getMostSpecificCause().getClass().getSimpleName());
            throw unavailable();
        }
        JsonNode body = read(res.getBody());
        if (res.getStatusCode().is2xxSuccessful()
                && "success".equals(body.path("type").asString(""))) return;
        log.error(
                "MSG91 refused an OTP (HTTP {}, {})",
                res.getStatusCode().value(),
                body.path("message").asString("no message"));
        throw unavailable();
    }

    private static JsonNode read(String body) {
        try {
            return JsonMapper.shared().readTree(body == null || body.isBlank() ? "{}" : body);
        } catch (RuntimeException e) {
            return JsonMapper.shared().createObjectNode();
        }
    }

    private static AppException unavailable() {
        return new AppException(
                HttpStatus.BAD_GATEWAY,
                "SMS_UNAVAILABLE",
                "We could not send the code right now. Please try again in a moment.");
    }
}

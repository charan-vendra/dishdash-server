package in.dishdash.payout.web;

import in.dishdash.payout.payout.PayoutService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The payout provider calls this. It is public; the body only names a payout, whose state is read from the provider. */
@RestController
@RequestMapping("/api/v1/payouts/webhook")
@RequiredArgsConstructor
public class PayoutWebhookController {
    private final PayoutService payouts;

    @PostMapping(consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    Map<String, Object> form(@RequestParam MultiValueMap<String, String> body) {
        return received(body.toSingleValueMap());
    }

    @PostMapping
    Map<String, Object> json(@RequestBody(required = false) Map<String, Object> body) {
        return received(body == null ? Map.of() : body);
    }

    private Map<String, Object> received(Map<String, ?> body) {
        payouts.handleWebhook(body);
        return Map.of("received", true);
    }
}

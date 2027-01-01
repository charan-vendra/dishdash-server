package in.dishdash.payment.web;

import in.dishdash.payment.payment.PaymentService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The gateway calls this, not an app. It is public (no login) because its protection is the gateway's signature, which is
 * verified before anything changes.
 */
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentWebhookController {
    private final PaymentService payments;

    /** PayU posts a form. */
    @PostMapping(path = "/webhook", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    Map<String, Object> form(@RequestParam MultiValueMap<String, String> body) {
        return received(body.toSingleValueMap());
    }

    @PostMapping("/webhook")
    Map<String, Object> json(@RequestBody(required = false) Map<String, Object> body) {
        return received(body == null ? Map.of() : body);
    }

    private Map<String, Object> received(Map<String, ?> body) {
        payments.handleCallback(body);
        return Map.of("received", true);
    }

    /** Where the gateway sends a customer's browser after paying. No effect: the server decides on its own. */
    @PostMapping("/return")
    ResponseEntity<String> returned() {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/plain; charset=utf-8"))
                .body("Thank you. You can close this page and return to the DishDash app.");
    }
}

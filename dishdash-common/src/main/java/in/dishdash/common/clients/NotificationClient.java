package in.dishdash.common.clients;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** Sent at once and never queued, so a one-time code is not stored in any broker or table. */
@FeignClient(name = "notification-service", contextId = "notifications")
public interface NotificationClient {
    record Otp(String phone, String code, int ttlMinutes) {
        @Override
        public String toString() {
            return "Otp[redacted]";
        }
    }

    record Email(String to, String subject, String text) {
        @Override
        public String toString() {
            return "Email[redacted]";
        }
    }

    @PostMapping("/internal/sms/otp")
    void sendOtp(@RequestBody Otp otp);

    @PostMapping("/internal/email")
    void sendEmail(@RequestBody Email email);
}

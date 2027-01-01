package in.dishdash.notification.message;

import in.dishdash.common.clients.NotificationClient;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For the other services: see NotificationClient. */
@RestController
@RequiredArgsConstructor
public class MessageController {
    private final SmsSender sms;
    private final EmailSender email;

    @PostMapping("/internal/sms/otp")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void otp(@RequestBody NotificationClient.Otp o) {
        sms.sendOtp(o.phone(), o.code(), o.ttlMinutes());
    }

    @PostMapping("/internal/email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void email(@RequestBody NotificationClient.Email e) {
        email.send(e.to(), e.subject(), e.text());
    }
}

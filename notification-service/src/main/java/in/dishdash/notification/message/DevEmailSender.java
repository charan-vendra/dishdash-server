package in.dishdash.notification.message;

import lombok.extern.slf4j.Slf4j;

/** Writes the message to the log instead of sending it. */
@Slf4j
public class DevEmailSender implements EmailSender {
    @Override
    public void send(String to, String subject, String text) {
        log.warn("[DEV EMAIL] to={} subject=\"{}\" text=\"{}\"", to, subject, text);
    }
}

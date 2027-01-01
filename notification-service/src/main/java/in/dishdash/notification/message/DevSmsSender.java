package in.dishdash.notification.message;

import lombok.extern.slf4j.Slf4j;

/** DEVELOPMENT ONLY: writes the message to the log instead of sending it. */
@Slf4j
public class DevSmsSender implements SmsSender {
    @Override
    public void sendOtp(String to, String code, int ttlMinutes) {
        log.warn(
                "[DEV SMS] to={} text=\"{} is your DishDash verification code. Valid for {} minutes. Do not share it with anyone.\"",
                to,
                code,
                ttlMinutes);
    }
}

package in.dishdash.notification.message;

/**
 * Delivers a one-time code that we made and check ourselves. India needs a pre-approved template (DLT) with the code as a
 * variable, so the wording belongs to the provider.
 */
public interface SmsSender {
    void sendOtp(String phoneE164, String code, int ttlMinutes);
}

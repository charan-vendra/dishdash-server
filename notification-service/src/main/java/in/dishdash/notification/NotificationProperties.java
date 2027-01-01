package in.dishdash.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("dishdash.notification")
public record NotificationProperties(
        Sms smsProvider,
        String msg91AuthKey,
        String msg91OtpTemplateId,
        String msg91Url,
        Email emailProvider,
        String emailFrom,
        Push pushProvider,
        String expoAccessToken,
        String expoUrl) {
    public enum Sms {
        DEV,
        MSG91
    }

    public enum Email {
        DEV,
        SMTP
    }

    public enum Push {
        DEV,
        EXPO
    }
}

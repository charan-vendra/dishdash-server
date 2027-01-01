package in.dishdash.notification;

import static in.dishdash.common.config.DishDashProperties.require;

import in.dishdash.common.config.DishDashProperties;
import in.dishdash.common.web.ProviderHttp;
import in.dishdash.notification.message.DevEmailSender;
import in.dishdash.notification.message.DevSmsSender;
import in.dishdash.notification.message.EmailSender;
import in.dishdash.notification.message.Msg91SmsSender;
import in.dishdash.notification.message.SmsSender;
import in.dishdash.notification.message.SmtpEmailSender;
import in.dishdash.notification.push.DevPushSender;
import in.dishdash.notification.push.ExpoPushSender;
import in.dishdash.notification.push.PushSender;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/** Picks the sender for each channel. Only the chosen one is made, so the others need no credentials. */
@Slf4j
@Configuration
public class ProviderConfig {

    @Bean
    SmsSender smsSender(NotificationProperties p, DishDashProperties app) {
        if (p.smsProvider() == NotificationProperties.Sms.DEV) {
            app.refuseDevInProduction("SMS_PROVIDER", "dev");
            return new DevSmsSender();
        }
        String because = "SMS_PROVIDER=msg91";
        return new Msg91SmsSender(
                ProviderHttp.client(),
                p.msg91Url(),
                require("MSG91_AUTH_KEY", p.msg91AuthKey(), because),
                require("MSG91_OTP_TEMPLATE_ID", p.msg91OtpTemplateId(), because));
    }

    @Bean
    EmailSender emailSender(NotificationProperties p, DishDashProperties app, JavaMailSender mail) {
        if (p.emailProvider() == NotificationProperties.Email.SMTP)
            return new SmtpEmailSender(mail, require("EMAIL_FROM", p.emailFrom(), "EMAIL_PROVIDER=smtp"));
        if (app.isProduction())
            log.warn("EMAIL_PROVIDER=dev: admin invitations and password resets are written to this log, not emailed");
        return new DevEmailSender();
    }

    @Bean
    PushSender pushSender(NotificationProperties p) {
        return p.pushProvider() == NotificationProperties.Push.EXPO
                ? new ExpoPushSender(ProviderHttp.client(), p.expoUrl(), p.expoAccessToken())
                : new DevPushSender();
    }
}

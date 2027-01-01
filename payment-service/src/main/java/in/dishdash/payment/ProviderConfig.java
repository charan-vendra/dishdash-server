package in.dishdash.payment;

import static in.dishdash.common.config.DishDashProperties.require;

import in.dishdash.common.config.DishDashProperties;
import in.dishdash.common.web.ProviderHttp;
import in.dishdash.payment.gateway.DevPaymentProvider;
import in.dishdash.payment.gateway.PaymentProvider;
import in.dishdash.payment.gateway.PayuPaymentProvider;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Only the configured gateway is made, so PayU needs no credentials while the simulator is in use. */
@Configuration
public class ProviderConfig {
    @Bean
    PaymentProvider paymentProvider(PaymentProperties p, DishDashProperties app, JsonMapper json, Clock clock) {
        if (p.provider() == PaymentProperties.Provider.DEV) {
            app.refuseDevInProduction("PAYMENT_PROVIDER", "dev");
            return new DevPaymentProvider();
        }
        String because = "PAYMENT_PROVIDER=payu";
        String api = require("PUBLIC_API_URL", p.publicApiUrl(), because);
        if (!api.startsWith("https://"))
            throw new IllegalStateException("PUBLIC_API_URL must be https:// so PayU can call it");
        return new PayuPaymentProvider(
                ProviderHttp.client(),
                json,
                clock,
                new PayuPaymentProvider.Settings(
                        require("PAYU_MERCHANT_KEY", p.payuKey(), because),
                        require("PAYU_MERCHANT_SALT", p.payuSalt(), because),
                        p.paymentUrl(),
                        p.verifyUrl(),
                        api.replaceAll("/+$", "")));
    }
}

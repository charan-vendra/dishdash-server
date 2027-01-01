package in.dishdash.payout;

import static in.dishdash.common.config.DishDashProperties.require;

import in.dishdash.common.config.DishDashProperties;
import in.dishdash.common.crypto.Encryptor;
import in.dishdash.common.web.ProviderHttp;
import in.dishdash.payout.provider.DevPayoutProvider;
import in.dishdash.payout.provider.ManualPayoutProvider;
import in.dishdash.payout.provider.PayoutProvider;
import in.dishdash.payout.provider.PayuPayoutProvider;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class ProviderConfig {
    @Bean
    Encryptor encryptor(PayoutProperties p, DishDashProperties app) {
        return Encryptor.fromSetting(p.encryptionKey(), app.isProduction());
    }

    /** Only the configured provider is made, so PayU needs no credentials while another one is in use. */
    @Bean
    PayoutProvider payoutProvider(
            PayoutProperties p, DishDashProperties app, StringRedisTemplate redis, JsonMapper json, Clock clock) {
        return switch (p.provider()) {
            case DEV -> {
                app.refuseDevInProduction("PAYOUT_PROVIDER", "dev");
                yield new DevPayoutProvider(redis);
            }
            case MANUAL -> new ManualPayoutProvider();
            case PAYU -> payu(p, json, clock);
        };
    }

    private static PayoutProvider payu(PayoutProperties p, JsonMapper json, Clock clock) {
        String because = "PAYOUT_PROVIDER=payu";
        String base = blank(p.payuBaseUrl()) ? p.payuEnv().baseUrl : p.payuBaseUrl().replaceAll("/+$", "");
        return new PayuPayoutProvider(
                ProviderHttp.client(),
                json,
                clock,
                new PayuPayoutProvider.Settings(
                        require("PAYU_PAYOUT_CLIENT_ID", p.payuClientId(), because),
                        require("PAYU_PAYOUT_CLIENT_SECRET", p.payuClientSecret(), because),
                        require("PAYU_PAYOUT_MERCHANT_ID", p.payuMerchantId(), because),
                        base + p.payuEnv().transferPath,
                        base + "/payment/listTransactions",
                        blank(p.payuTokenUrl()) ? p.payuEnv().tokenUrl : p.payuTokenUrl()));
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}

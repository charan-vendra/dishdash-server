package in.dishdash.payout;

import in.dishdash.payout.account.BeneficiaryType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("dishdash.payout")
public record PayoutProperties(
        Provider provider,
        String encryptionKey,
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal restaurantCommissionPercent,
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal deliveryCommissionPercent,
        @NotNull @Positive BigDecimal minRestaurant,
        @NotNull @Positive BigDecimal minDelivery,
        PayuEnv payuEnv,
        String payuClientId,
        String payuClientSecret,
        String payuMerchantId,
        String payuBaseUrl,
        String payuTokenUrl) {
    public enum Provider {
        DEV,
        MANUAL,
        PAYU
    }

    /** PayU documents different transfer paths for test and production. */
    public enum PayuEnv {
        TEST("https://uatoneapi.payu.in/payout", "/v2/payment", "https://uat-accounts.payu.in/oauth/token"),
        PRODUCTION("https://payout.payumoney.com/payout", "/payment", "https://accounts.payu.in/oauth/token");

        final String baseUrl;
        final String transferPath;
        final String tokenUrl;

        PayuEnv(String baseUrl, String transferPath, String tokenUrl) {
            this.baseUrl = baseUrl;
            this.transferPath = transferPath;
            this.tokenUrl = tokenUrl;
        }
    }

    public BigDecimal minimum(BeneficiaryType type) {
        return type == BeneficiaryType.RESTAURANT ? minRestaurant : minDelivery;
    }

    /** Never prints the secrets. */
    @Override
    public String toString() {
        return "PayoutProperties[provider=" + provider + "]";
    }
}

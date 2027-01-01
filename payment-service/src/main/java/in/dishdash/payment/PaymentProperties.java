package in.dishdash.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("dishdash.payment")
public record PaymentProperties(
        Provider provider,
        PayuEnv payuEnv,
        String payuKey,
        String payuSalt,
        String payuPaymentUrl,
        String payuVerifyUrl,
        String publicApiUrl,
        String placeholderEmailDomain) {
    public enum Provider {
        DEV,
        PAYU
    }

    public enum PayuEnv {
        TEST("https://test.payu.in/_payment", "https://test.payu.in/merchant/postservice.php?form=2"),
        PRODUCTION("https://secure.payu.in/_payment", "https://info.payu.in/merchant/postservice.php?form=2");

        final String paymentUrl;
        final String verifyUrl;

        PayuEnv(String paymentUrl, String verifyUrl) {
            this.paymentUrl = paymentUrl;
            this.verifyUrl = verifyUrl;
        }
    }

    String paymentUrl() {
        return blank(payuPaymentUrl) ? payuEnv.paymentUrl : payuPaymentUrl;
    }

    String verifyUrl() {
        return blank(payuVerifyUrl) ? payuEnv.verifyUrl : payuVerifyUrl;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}

package in.dishdash.common.web;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.web.client.RestClient;

/** For calling outside providers (payment gateway, SMS, push). */
public final class ProviderHttp {
    private ProviderHttp() {}

    /** Not Spring's shared builder: that one records every URL in traces, and some providers take secrets in the URL. */
    public static RestClient client() {
        return RestClient.builder()
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk()
                        // No HTTP/2 upgrade attempt: proxies and plain-http servers may answer it by dropping the request.
                        .withHttpClientCustomizer(c -> c.version(HttpClient.Version.HTTP_1_1))
                        .build(HttpClientSettings.defaults()
                                .withConnectTimeout(Duration.ofSeconds(5))
                                .withReadTimeout(Duration.ofSeconds(15))))
                .build();
    }
}

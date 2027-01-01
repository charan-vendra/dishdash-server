package in.dishdash.notification;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import in.dishdash.common.error.AppException;
import in.dishdash.notification.message.Msg91SmsSender;
import in.dishdash.notification.push.ExpoPushSender;
import in.dishdash.notification.push.PushSender.Push;
import in.dishdash.notification.push.PushSender.Result;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@WireMockTest
@ExtendWith(OutputCaptureExtension.class)
class ProvidersTest {
    private static Msg91SmsSender msg91(WireMockRuntimeInfo wm) {
        return new Msg91SmsSender(
                in.dishdash.common.web.ProviderHttp.client(), wm.getHttpBaseUrl() + "/api/v5/otp", "secret-key", "tpl123");
    }

    private static ExpoPushSender expo(WireMockRuntimeInfo wm, String token) {
        return new ExpoPushSender(in.dishdash.common.web.ProviderHttp.client(), wm.getHttpBaseUrl() + "/push", token);
    }

    private static List<Push> pushes(int n) {
        return IntStream.range(0, n)
                .mapToObj(i -> new Push("ExponentPushToken[" + i + "]", "T", "B", Map.of("type", "order")))
                .toList();
    }

    @Test
    void msg91GetsOurCodeAndTheNumberWithoutPlus(WireMockRuntimeInfo wm) {
        stubFor(post(anyUrl()).willReturn(okJson("{\"type\":\"success\"}")));
        msg91(wm).sendOtp("+919848022338", "123456", 5);
        verify(postRequestedFor(urlPathEqualTo("/api/v5/otp"))
                .withHeader("authkey", equalTo("secret-key"))
                .withQueryParam("template_id", equalTo("tpl123"))
                .withQueryParam("mobile", equalTo("919848022338"))
                .withQueryParam("otp", equalTo("123456"))
                .withQueryParam("otp_expiry", equalTo("5")));
    }

    @Test
    void msg91FailuresAreAllTheSameAndLeakNothing(WireMockRuntimeInfo wm, CapturedOutput out) {
        for (var answer : List.of(
                okJson("{\"type\":\"error\",\"message\":\"The template ID is invalid.\"}"),
                aResponse().withStatus(401).withBody("{\"type\":\"error\"}"),
                aResponse().withStatus(500).withBody("<html>"),
                aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER))) {
            stubFor(post(anyUrl()).willReturn(answer));
            AppException e = catchThrowableOfType(
                    AppException.class, () -> msg91(wm).sendOtp("+919848022338", "123456", 5));
            assertThat(e.status()).isEqualTo(502);
            assertThat(e.code()).isEqualTo("SMS_UNAVAILABLE");
        }
        assertThat(out.getAll()).contains("The template ID is invalid.").doesNotContain("123456", "secret-key");
    }

    @Test
    void expoSendsInBatchesOfAHundred(WireMockRuntimeInfo wm) {
        stubFor(post("/push").willReturn(okJson("{\"data\":[{\"status\":\"ok\"}]}")));
        List<Result> r = expo(wm, "tok").send("customer", pushes(150));
        assertThat(r).hasSize(150);
        assertThat(r.getFirst()).isEqualTo(new Result(true, false, null));
        assertThat(r.get(1).error()).isEqualTo("No ticket returned");
        verify(2, postRequestedFor(urlEqualTo("/push")).withHeader("Authorization", equalTo("Bearer tok")));
        verify(postRequestedFor(urlEqualTo("/push"))
                .withRequestBody(matchingJsonPath("$[0].channelId", equalTo("orders")))
                .withRequestBody(matchingJsonPath("$[0].priority", equalTo("high")))
                .withRequestBody(matchingJsonPath("$[99].to"))
                .withRequestBody(not(matchingJsonPath("$[100]"))));
    }

    @Test
    void expoTellsDeadTokensFromOtherFailures(WireMockRuntimeInfo wm) {
        stubFor(post("/push").willReturn(okJson("""
                {"data":[{"status":"error","message":"m","details":{"error":"DeviceNotRegistered"}},
                         {"status":"error","message":"Too big"}]}""")));
        List<Result> r = expo(wm, "").send("customer", pushes(2));
        assertThat(r.get(0).invalidToken()).isTrue();
        assertThat(r.get(1)).isEqualTo(new Result(false, false, "Too big"));
        verify(postRequestedFor(urlEqualTo("/push")).withoutHeader("Authorization"));

        stubFor(post("/push").willReturn(serverError()));
        assertThat(expo(wm, "").send("customer", pushes(1)))
                .containsExactly(new Result(false, false, "HTTP 500"));
    }
}

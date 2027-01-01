package in.dishdash.common.clients;

import static org.assertj.core.api.Assertions.assertThat;

import feign.FeignException;
import feign.Request;
import feign.Response;
import in.dishdash.common.error.AppException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class FeignSupportTest {
    private final FeignSupport.Errors errors = new FeignSupport.Errors(JsonMapper.shared());

    private Exception decode(int status, String body) {
        Request r = Request.create(Request.HttpMethod.GET, "http://x/internal", Map.of(), null, null, null);
        return errors.decode(
                "X#y()",
                Response.builder()
                        .status(status)
                        .request(r)
                        .headers(Map.of())
                        .body(body, StandardCharsets.UTF_8)
                        .build());
    }

    @Test
    void aRefusalKeepsItsCodeMessageAndDetails() {
        Exception e = decode(409, "{\"error\":{\"code\":\"X\",\"message\":\"No\",\"details\":[\"a\"],\"requestId\":\"r\"}}");
        assertThat(e).isInstanceOfSatisfying(AppException.class, a -> {
            assertThat(a.status()).isEqualTo(409);
            assertThat(a.code()).isEqualTo("X");
            assertThat(a.getMessage()).isEqualTo("No");
            assertThat(a.details()).isEqualTo(List.of("a"));
        });
    }

    @Test
    void aBrokenServiceIsNotARefusal() {
        assertThat(decode(500, "{\"error\":{\"code\":\"INTERNAL_ERROR\",\"message\":\"x\"}}"))
                .isInstanceOf(FeignException.class);
        assertThat(decode(502, "<html>")).isInstanceOf(FeignException.class);
        assertThat(decode(503, "")).isInstanceOf(FeignException.class);
    }
}

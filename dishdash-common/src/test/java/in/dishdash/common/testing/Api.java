package in.dishdash.common.testing;

import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.auth.InternalTokens;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Calls the service the way an app does: {@code api.as(token).post(path, body).expect(201).json()}. */
@RequiredArgsConstructor
public class Api {
    private final MockMvc mvc;
    private final JsonMapper json;
    private final InternalTokens internal;
    private final Map<String, String> headers;

    public static Map<String, Object> body(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], pairs[i + 1]);
        return m;
    }

    public Api with(String header, String value) {
        Map<String, String> h = new LinkedHashMap<>(headers);
        h.put(header, value);
        return new Api(mvc, json, internal, h);
    }

    public Api as(String token) {
        return with("Authorization", "Bearer " + token);
    }

    /** As another DishDash service. */
    public Api internal() {
        return with(InternalTokens.HEADER, internal.issue());
    }

    public Response get(String path) {
        return send(HttpMethod.GET, path, null);
    }

    public Response post(String path) {
        return send(HttpMethod.POST, path, null);
    }

    public Response post(String path, Object body) {
        return send(HttpMethod.POST, path, body);
    }

    public Response put(String path, Object body) {
        return send(HttpMethod.PUT, path, body);
    }

    public Response patch(String path, Object body) {
        return send(HttpMethod.PATCH, path, body);
    }

    public Response delete(String path) {
        return send(HttpMethod.DELETE, path, null);
    }

    public Response send(HttpMethod method, String path, Object body) {
        MockHttpServletRequestBuilder r = MockMvcRequestBuilders.request(method, java.net.URI.create(path));
        headers.forEach(r::header);
        if (body instanceof byte[] raw) r.content(raw);
        else if (body != null)
            r.contentType("application/json").content(body instanceof String s ? s : json.writeValueAsString(body));
        try {
            return new Response(method + " " + path, mvc.perform(r).andReturn().getResponse(), json);
        } catch (Exception e) {
            throw new AssertionError(method + " " + path + " threw", e);
        }
    }

    public record Response(String request, MockHttpServletResponse raw, JsonMapper mapper) {
        public int status() {
            return raw.getStatus();
        }

        public String text() {
            try {
                return raw.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
            } catch (java.io.UnsupportedEncodingException e) {
                throw new IllegalStateException(e);
            }
        }

        public JsonNode json() {
            return mapper.readTree(text());
        }

        public Response expect(int status) {
            assertThat(raw.getStatus()).as("%s answered %s", request, text()).isEqualTo(status);
            return this;
        }

        public Response expect(int status, String code) {
            expect(status);
            assertThat(json().path("error").path("code").asString("")).as(request).isEqualTo(code);
            return this;
        }
    }
}

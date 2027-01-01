package in.dishdash.common.clients;

import feign.FeignException;
import feign.Request;
import feign.RequestInterceptor;
import feign.Response;
import feign.RetryableException;
import feign.Retryer;
import feign.codec.ErrorDecoder;
import in.dishdash.common.auth.InternalTokens;
import in.dishdash.common.error.AppException;
import in.dishdash.common.web.RequestIdFilter;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** How services talk to each other over HTTP. */
public final class FeignSupport {
    private FeignSupport() {}

    /** Every call proves it is ours and carries the request id on. */
    public static RequestInterceptor identify(InternalTokens tokens) {
        return t -> {
            t.header(InternalTokens.HEADER, tokens.issue());
            String id = MDC.get(RequestIdFilter.MDC_KEY);
            if (id != null) t.header(RequestIdFilter.HEADER, id);
        };
    }

    /** Only reads are repeated: a write that timed out may have happened. */
    public static class RetryReads implements Retryer {
        private int attempt = 1;

        @Override
        public void continueOrPropagate(RetryableException e) {
            if (e.method() != Request.HttpMethod.GET || attempt++ >= 3) throw e;
            try {
                Thread.sleep(100L * attempt);
            } catch (InterruptedException i) {
                Thread.currentThread().interrupt();
                throw e;
            }
        }

        @Override
        public Retryer clone() {
            return new RetryReads();
        }
    }

    /**
     * A refusal by the other service (its code, message and details) becomes the same refusal here, so the app sees the
     * original reason. Anything that means "that service is broken" stays a FeignException, which the circuit breaker counts.
     */
    @RequiredArgsConstructor
    public static class Errors implements ErrorDecoder {
        private static final Set<String> BROKEN = Set.of("INTERNAL_ERROR", "SERVICE_UNAVAILABLE");
        private final JsonMapper json;

        @Override
        public Exception decode(String method, Response response) {
            FeignException failure = FeignException.errorStatus(method, response);
            try {
                JsonNode error = json.readTree(failure.contentUTF8()).path("error");
                String code = error.path("code").asString("");
                if (code.isEmpty() || BROKEN.contains(code)) return failure;
                JsonNode details = error.path("details");
                return new AppException(
                        response.status(),
                        code,
                        error.path("message").asString(""),
                        details.isMissingNode() ? null : json.treeToValue(details, Object.class));
            } catch (JacksonException e) {
                return failure;
            }
        }
    }
}

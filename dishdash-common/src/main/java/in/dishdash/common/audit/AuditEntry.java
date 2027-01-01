package in.dishdash.common.audit;

import in.dishdash.common.web.RequestContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** One line of the audit trail: who did what to what, and what changed. */
public record AuditEntry(
        String actorId,
        String actorType,
        String action,
        String targetType,
        String targetId,
        Map<String, Object> before,
        Map<String, Object> after,
        Map<String, Object> metadata,
        RequestContext ctx) {

    private static final Pattern SENSITIVE = Pattern.compile(
            "pass(word)?|secret|token|totp|hash|otp|card|cvv|authorization", Pattern.CASE_INSENSITIVE);

    public static AuditEntry of(String actorType, Object actorId, String action, RequestContext ctx) {
        return new AuditEntry(
                actorId == null ? null : actorId.toString(), actorType, action, null, null, null, null, null, ctx);
    }

    public static AuditEntry admin(Object actorId, String action, RequestContext ctx) {
        return of("ADMIN", actorId, action, ctx);
    }

    public AuditEntry target(String type, Object id) {
        return new AuditEntry(actorId, actorType, action, type, id == null ? null : id.toString(), before, after, metadata, ctx);
    }

    public AuditEntry before(Map<String, Object> v) {
        return new AuditEntry(actorId, actorType, action, targetType, targetId, v, after, metadata, ctx);
    }

    public AuditEntry after(Map<String, Object> v) {
        return new AuditEntry(actorId, actorType, action, targetType, targetId, before, v, metadata, ctx);
    }

    public AuditEntry metadata(Map<String, Object> v) {
        return new AuditEntry(actorId, actorType, action, targetType, targetId, before, after, v, ctx);
    }

    /** Null-tolerant map: {@code fields("status", "ACTIVE", "reason", null)}. */
    public static Map<String, Object> fields(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], pairs[i + 1]);
        return m;
    }

    /** What is published: sensitive values are replaced first, so an audit trail never becomes a secret store. */
    public Map<String, Object> toPayload() {
        RequestContext c = ctx == null ? RequestContext.NONE : ctx;
        return fields(
                "actorId", actorId,
                "actorType", actorType,
                "action", action,
                "targetType", targetType,
                "targetId", targetId,
                "before", redact(before, 0),
                "after", redact(after, 0),
                "metadata", redact(metadata, 0),
                "ip", c.ip(),
                "userAgent", c.userAgent(),
                "requestId", c.requestId());
    }

    public static Object redact(Object value, int depth) {
        if (!(value instanceof Map<?, ?> || value instanceof List<?>)) return value;
        if (depth > 6) return "[TRUNCATED]";
        if (value instanceof List<?> l) return l.stream().map(v -> redact(v, depth + 1)).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        ((Map<?, ?>) value).forEach((k, v) -> out.put(
                String.valueOf(k),
                SENSITIVE.matcher(String.valueOf(k)).find() ? "[REDACTED]" : redact(v, depth + 1)));
        return out;
    }
}

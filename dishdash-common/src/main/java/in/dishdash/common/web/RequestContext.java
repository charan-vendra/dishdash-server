package in.dishdash.common.web;

/** Where a request came from. Controllers simply declare a parameter of this type; it ends up in the audit log. */
public record RequestContext(String ip, String userAgent, String requestId) {
    public static final RequestContext NONE = new RequestContext(null, null, null);
}

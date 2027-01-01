package in.dishdash.common.auth;

import java.lang.annotation.*;

/** Requests per minute, per client address, for this route. Routes without it get the default (120). */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Throttle {
    int value();
}

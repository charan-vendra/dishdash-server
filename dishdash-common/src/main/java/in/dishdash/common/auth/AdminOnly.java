package in.dishdash.common.auth;

import java.lang.annotation.*;

/** Admin-only route that additionally needs ALL listed permissions. */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface AdminOnly {
    String[] value() default {};
}

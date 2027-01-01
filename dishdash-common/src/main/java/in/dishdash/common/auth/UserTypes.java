package in.dishdash.common.auth;

import java.lang.annotation.*;

/** Restricts a route to one or more account types. */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface UserTypes {
    UserType[] value();
}

package in.dishdash.common.web;

import java.lang.annotation.*;

/**
 * Binds the whole query string to one validated object. Unlike Spring's default binding it refuses parameters the object
 * does not have, the same as request bodies.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface QueryParams {}

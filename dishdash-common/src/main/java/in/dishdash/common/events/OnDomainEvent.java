package in.dishdash.common.events;

import java.lang.annotation.*;

/**
 * Marks a bean method (taking one {@link StoredEvent}) as a handler. Handlers are called AT LEAST ONCE and must be
 * idempotent.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface OnDomainEvent {
    String[] value();
}

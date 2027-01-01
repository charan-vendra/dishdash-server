package in.dishdash.common.web;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.Email;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Like {@link Email}, but the domain needs a dot ("a@b" is not an address anyone can receive mail at). */
@Email(regexp = "^[^@\\s]+@[^@\\s]+\\.[^@\\s.]{2,}$")
@ReportAsSingleViolation
@Constraint(validatedBy = {})
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface EmailAddress {
    String message() default "must be an email";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}

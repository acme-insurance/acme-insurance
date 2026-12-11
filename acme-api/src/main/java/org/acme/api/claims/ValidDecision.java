package org.acme.api.claims;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * Class-level constraint on {@link DecisionRequest}: an approval needs an amount, a rejection has none.
 */
@Documented
@Constraint(validatedBy = DecisionAmountValidator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidDecision {

    /**
     * The violation message.
     *
     * @return the message
     */
    String message() default "An approval needs an amount and a rejection has none";

    /**
     * The validation groups.
     *
     * @return the groups
     */
    Class<?>[] groups() default {};

    /**
     * The payload.
     *
     * @return the payload
     */
    Class<? extends Payload>[] payload() default {};
}

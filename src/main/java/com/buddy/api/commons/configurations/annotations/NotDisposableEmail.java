package com.buddy.api.commons.configurations.annotations;

import com.buddy.api.commons.configurations.annotations.validators.DisposableEmailValidator;
import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Documented
@Constraint(validatedBy = DisposableEmailValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface NotDisposableEmail {

    String message() default "Account email cannot use a disposable domain";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}

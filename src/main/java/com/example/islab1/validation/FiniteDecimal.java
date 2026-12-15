package com.example.islab1.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.*;

@Documented
@Constraint(validatedBy = FiniteDecimalValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface FiniteDecimal {

    String message() default "Некорректное число: не более {integer} цифр до запятой и {fraction} после";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    int integer() default 6;

    int fraction() default 2;
}

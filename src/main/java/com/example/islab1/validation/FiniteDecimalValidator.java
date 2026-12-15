package com.example.islab1.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.math.BigDecimal;

public class FiniteDecimalValidator implements ConstraintValidator<FiniteDecimal, Number> {

    private int maxIntegerDigits;
    private int maxFractionDigits;

    @Override
    public void initialize(FiniteDecimal annotation) {
        this.maxIntegerDigits = annotation.integer();
        this.maxFractionDigits = annotation.fraction();
    }

    @Override
    public boolean isValid(Number value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        double asDouble = value.doubleValue();
        if (!Double.isFinite(asDouble)) {
            return false;
        }
        BigDecimal decimal;
        try {
            decimal = new BigDecimal(value.toString()).stripTrailingZeros();
        } catch (NumberFormatException e) {
            return false;
        }
        int fractionDigits = Math.max(decimal.scale(), 0);
        int integerDigits = decimal.precision() - decimal.scale();
        return integerDigits <= maxIntegerDigits && fractionDigits <= maxFractionDigits;
    }
}

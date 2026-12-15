package com.example.islab1.dto.request;

import com.example.islab1.validation.FiniteDecimal;
import com.example.islab1.validation.PlainDecimalDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.*;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class CoordinatesRequest {
    private Long existingId;

    @JsonDeserialize(using = PlainDecimalDeserializer.class)
    @FiniteDecimal(integer = 3, fraction = 2, message = "X: не более 3 цифр до запятой и 2 после")
    @Max(value = 256, message = "X must be <= 256")
    private Float x;

    @JsonDeserialize(using = PlainDecimalDeserializer.class)
    @FiniteDecimal(integer = 6, fraction = 2, message = "Y: не более 6 цифр до запятой и 2 после")
    @DecimalMin(value = "-533", inclusive = false, message = "Y must be > -533")
    private Float y;
}

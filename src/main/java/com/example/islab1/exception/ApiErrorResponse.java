package com.example.islab1.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiErrorResponse {
    private int status;
    private String message;
    private String code;

    public ApiErrorResponse(int status, String message) {
        this.status = status;
        this.message = message;
    }
}

package com.example.islab1.imports;

import org.springframework.http.HttpStatus;

public record ImportResult(HttpStatus status, Object body) {
}

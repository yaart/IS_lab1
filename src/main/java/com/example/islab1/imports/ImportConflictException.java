package com.example.islab1.imports;

import lombok.Getter;

import java.util.List;

@Getter
public class ImportConflictException extends RuntimeException {

    private final List<ImportError> errors;
    private final int totalErrors;

    public ImportConflictException(String message, List<ImportError> errors, int totalErrors) {
        super(message);
        this.errors = List.copyOf(errors);
        this.totalErrors = totalErrors;
    }
}

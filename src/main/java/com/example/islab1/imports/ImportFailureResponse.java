package com.example.islab1.imports;

import java.util.List;

public record ImportFailureResponse(Long importId, String status, String message,
                                    List<ImportError> errors, Integer totalErrors) {
}

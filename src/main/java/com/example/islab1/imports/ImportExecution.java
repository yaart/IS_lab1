package com.example.islab1.imports;

import java.util.List;

public record ImportExecution(
        Long importId,
        List<ParsedHuman> rows,
        String errorSummary,
        String errorDetails,
        Integer totalErrors,
        byte[] fileBytes,
        String fileName,
        String contentType
) {
}

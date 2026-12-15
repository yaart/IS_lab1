package com.example.islab1.imports;

import java.util.List;

public record ImportPreviewResponse(
        boolean valid,
        int totalRows,
        int validRows,
        int addedCount,
        List<ImportPreviewRow> rows,
        List<ImportError> errors,
        int totalErrors,
        String message
) {
}

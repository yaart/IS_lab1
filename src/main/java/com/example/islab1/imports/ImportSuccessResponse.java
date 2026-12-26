package com.example.islab1.imports;

import java.util.List;

public record ImportSuccessResponse(
        Long importId,
        String status,
        int addedCount,
        StorageStatus storageStatus,
        List<ImportError> errors
) {
}

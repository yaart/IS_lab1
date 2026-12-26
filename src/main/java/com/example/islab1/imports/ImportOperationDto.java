package com.example.islab1.imports;

import java.time.LocalDateTime;
import java.util.List;

public record ImportOperationDto(
        Long id,
        ImportStatus status,
        String username,
        Integer addedCount,
        LocalDateTime createdAt,
        LocalDateTime finishedAt,
        String fileName,
        String errorMessage,
        List<ImportError> errors,
        Integer totalErrors,
        StorageStatus storageStatus,
        Long fileSize,
        boolean fileAvailable
) {
}

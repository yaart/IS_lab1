package com.example.islab1.imports;

import java.util.List;

public record ImportExecutionOutcome(
        int addedCount,
        List<ImportError> conflictErrors,
        int totalConflictErrors,
        StorageStatus storageStatus,
        String fileKey
) {

    public boolean hasConflicts() {
        return !conflictErrors.isEmpty();
    }
}

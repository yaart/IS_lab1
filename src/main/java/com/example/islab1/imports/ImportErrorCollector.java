package com.example.islab1.imports;

import java.util.ArrayList;
import java.util.List;

public class ImportErrorCollector {

    public static final int MAX_ERRORS = 100;

    private final List<ImportError> errors = new ArrayList<>();
    private int totalErrors;

    public void add(Integer row, String field, String message) {
        totalErrors++;
        if (errors.size() < MAX_ERRORS) {
            errors.add(new ImportError(row, field, message));
        }
    }

    public boolean hasErrors() {
        return totalErrors > 0;
    }

    public List<ImportError> errors() {
        return List.copyOf(errors);
    }

    public int totalErrors() {
        return totalErrors;
    }
}

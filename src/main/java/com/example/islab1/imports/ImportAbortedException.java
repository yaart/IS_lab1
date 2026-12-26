package com.example.islab1.imports;

public class ImportAbortedException extends RuntimeException {

    public ImportAbortedException(String message) {
        super(message);
    }

    public ImportAbortedException(String message, Throwable cause) {
        super(message, cause);
    }
}

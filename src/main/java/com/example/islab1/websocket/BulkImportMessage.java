package com.example.islab1.websocket;

public record BulkImportMessage(String changeType, Long importId, int count) {
}

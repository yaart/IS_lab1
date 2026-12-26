package com.example.islab1.imports;

public record ImportFilePayload(String fileName, String contentType, byte[] data) {
}

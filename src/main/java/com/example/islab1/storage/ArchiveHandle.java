package com.example.islab1.storage;

public record ArchiveHandle(String txnId, String spoolKey, String checksum, long size) {
}

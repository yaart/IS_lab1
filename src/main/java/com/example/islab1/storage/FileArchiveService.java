package com.example.islab1.storage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileArchiveService {

    private static final String DEFAULT_CONTENT_TYPE = "application/json";

    private final SpoolStorageService spool;
    private final FileStorageFacade storage;

    public String buildFileKey(Long importId, String fileName) {
        return "imports/" + importId + "/" + SpoolStorageService.sanitize(fileName);
    }

    public ArchiveHandle stage(String txnId, String fileName, byte[] data) {
        String spoolKey = spool.stage(txnId + "-" + fileName, data);
        return new ArchiveHandle(txnId, spoolKey, sha256(data), data.length);
    }

    public void promote(ArchiveHandle handle, String fileKey, String contentType) {
        byte[] data = spool.load(handle.spoolKey());
        String effectiveContentType = contentType == null ? DEFAULT_CONTENT_TYPE : contentType;
        try {
            storage.put(fileKey, data, effectiveContentType);
            spool.discard(handle.spoolKey());
        } catch (StorageUnavailableException ex) {
            log.warn("Promotion of '{}' deferred: {}", fileKey, ex.getMessage());
            throw ex;
        }
    }

    public void abort(ArchiveHandle handle, String fileKey) {
        if (handle != null) {
            spool.discard(handle.spoolKey());
        }
        deleteQuietly(fileKey);
    }

    public byte[] readStored(String fileKey) {
        return storage.get(fileKey);
    }

    public byte[] readSpool(String spoolKey) {
        return spool.load(spoolKey);
    }

    public boolean spoolExists(String spoolKey) {
        return spoolKey != null && spool.exists(spoolKey);
    }

    public void discardSpool(String spoolKey) {
        if (spoolKey != null) {
            spool.discard(spoolKey);
        }
    }

    public void deleteQuietly(String fileKey) {
        if (fileKey == null) {
            return;
        }
        try {
            storage.delete(fileKey);
        } catch (RuntimeException ex) {
            log.warn("Failed to delete object '{}' during compensation: {}", fileKey, ex.getMessage());
        }
    }

    public byte[] loadSpool(ArchiveHandle handle) {
        return spool.load(handle.spoolKey());
    }

    public static String sha256(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(data));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}

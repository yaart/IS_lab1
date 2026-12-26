package com.example.islab1.storage;

import com.example.islab1.config.StorageProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

@Slf4j
@Service
public class SpoolStorageService {

    private final Path baseDir;

    public SpoolStorageService(StorageProperties properties) {
        this.baseDir = Path.of(properties.getSpoolDir());
        try {
            Files.createDirectories(baseDir);
        } catch (IOException ex) {
            throw new StorageException("Failed to create spool dir: " + baseDir, ex);
        }
        log.info("Local durable spool: {}", baseDir.toAbsolutePath());
    }

    public String stage(String key, byte[] data) {
        String safeKey = sanitize(key);
        Path target = baseDir.resolve(safeKey);
        try {
            Files.createDirectories(baseDir);
            Files.write(target, data,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE, StandardOpenOption.SYNC);
        } catch (IOException ex) {
            throw new StorageException("Failed to stage file into spool: " + safeKey, ex);
        }
        return safeKey;
    }

    public byte[] load(String key) {
        try {
            return Files.readAllBytes(baseDir.resolve(sanitize(key)));
        } catch (IOException ex) {
            throw new StorageException("Failed to read from spool: " + key, ex);
        }
    }

    public boolean exists(String key) {
        return Files.isRegularFile(baseDir.resolve(sanitize(key)));
    }

    public void discard(String key) {
        try {
            Files.deleteIfExists(baseDir.resolve(sanitize(key)));
        } catch (IOException ex) {
            log.warn("Failed to discard spool file '{}': {}", key, ex.getMessage());
        }
    }

    public static String sanitize(String key) {
        if (key == null || key.isBlank()) {
            return "file";
        }
        String flat = key.replace('\\', '/');
        int slash = flat.lastIndexOf('/');
        if (slash >= 0) {
            flat = flat.substring(slash + 1);
        }
        String safe = flat.replaceAll("[^A-Za-z0-9._-]", "_");
        return safe.isBlank() ? "file" : safe;
    }
}

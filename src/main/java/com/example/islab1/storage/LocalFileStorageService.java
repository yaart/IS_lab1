package com.example.islab1.storage;

import com.example.islab1.config.StorageProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

@Slf4j
@Service
@ConditionalOnProperty(prefix = "app.storage.minio", name = "enabled",
        havingValue = "false", matchIfMissing = true)
public class LocalFileStorageService implements FileStorage {

    private final Path baseDir;

    public LocalFileStorageService(StorageProperties properties) {
        this.baseDir = Path.of(properties.getSpoolDir(), "store");
        try {
            Files.createDirectories(baseDir);
        } catch (IOException ex) {
            throw new StorageException("Failed to create local storage dir: " + baseDir, ex);
        }
        log.info("Using LOCAL file storage fallback at {}", baseDir.toAbsolutePath());
    }

    @Override
    public String name() {
        return "local";
    }

    @Override
    public boolean isAvailable() {
        return Files.isDirectory(baseDir);
    }

    @Override
    public void put(String key, byte[] data, String contentType) {
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, data,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE, StandardOpenOption.SYNC);
        } catch (IOException ex) {
            throw new StorageException("Failed to write local object: " + key, ex);
        }
    }

    @Override
    public byte[] get(String key) {
        Path target = resolve(key);
        try {
            return Files.readAllBytes(target);
        } catch (IOException ex) {
            throw new StorageException("Failed to read local object: " + key, ex);
        }
    }

    @Override
    public boolean exists(String key) {
        return Files.isRegularFile(resolve(key));
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException ex) {
            throw new StorageException("Failed to delete local object: " + key, ex);
        }
    }

    private Path resolve(String key) {
        return baseDir.resolve(key).normalize();
    }
}

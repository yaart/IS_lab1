package com.example.islab1.storage;

import com.example.islab1.admin.FaultInjectionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class FileStorageFacade {

    private final FileStorage storage;
    private final FaultInjectionService faults;

    public String name() {
        return storage.name();
    }

    public boolean isAvailable() {
        if (faults.isStorageUnavailable()) {
            return false;
        }
        return storage.isAvailable();
    }

    public void put(String key, byte[] data, String contentType) {
        failIfUnavailable("put");
        storage.put(key, data, contentType);
    }

    public byte[] get(String key) {
        failIfUnavailable("get");
        return storage.get(key);
    }

    public boolean exists(String key) {
        failIfUnavailable("exists");
        return storage.exists(key);
    }

    public void delete(String key) {
        failIfUnavailable("delete");
        storage.delete(key);
    }

    private void failIfUnavailable(String operation) {
        if (faults.isStorageUnavailable()) {
            log.warn("Object storage is simulated as UNAVAILABLE, rejecting '{}'", operation);
            throw new StorageUnavailableException(
                    "Object storage unavailable (fault injection: storage-unavailable)");
        }
    }
}

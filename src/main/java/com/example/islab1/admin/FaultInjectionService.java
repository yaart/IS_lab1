package com.example.islab1.admin;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
public class FaultInjectionService {

    private final AtomicBoolean storageUnavailable;
    private final AtomicBoolean afterPrepareError;
    private final AtomicBoolean dbFailure;
    private final AtomicBoolean storagePrepareFail;

    public FaultInjectionService(
            @Value("${app.fault.storage-unavailable:false}") boolean storageUnavailable,
            @Value("${app.fault.after-prepare-error:false}") boolean afterPrepareError,
            @Value("${app.fault.db-failure:false}") boolean dbFailure,
            @Value("${app.fault.storage-prepare-fail:false}") boolean storagePrepareFail) {
        this.storageUnavailable = new AtomicBoolean(storageUnavailable);
        this.afterPrepareError = new AtomicBoolean(afterPrepareError);
        this.dbFailure = new AtomicBoolean(dbFailure);
        this.storagePrepareFail = new AtomicBoolean(storagePrepareFail);
    }

    public boolean isStorageUnavailable() {
        return storageUnavailable.get();
    }

    public boolean isAfterPrepareError() {
        return afterPrepareError.get();
    }

    public boolean isDbFailure() {
        return dbFailure.get();
    }

    public boolean isStoragePrepareFail() {
        return storagePrepareFail.get();
    }

    public void setStorageUnavailable(boolean value) {
        set("storage-unavailable", storageUnavailable, value);
    }

    public void setAfterPrepareError(boolean value) {
        set("after-prepare-error", afterPrepareError, value);
    }

    public void setDbFailure(boolean value) {
        set("db-failure", dbFailure, value);
    }

    public void setStoragePrepareFail(boolean value) {
        set("storage-prepare-fail", storagePrepareFail, value);
    }

    public Map<String, Boolean> snapshot() {
        Map<String, Boolean> result = new LinkedHashMap<>();
        result.put("storageUnavailable", storageUnavailable.get());
        result.put("afterPrepareError", afterPrepareError.get());
        result.put("dbFailure", dbFailure.get());
        result.put("storagePrepareFail", storagePrepareFail.get());
        return result;
    }

    public void reset() {
        storageUnavailable.set(false);
        afterPrepareError.set(false);
        dbFailure.set(false);
        storagePrepareFail.set(false);
        log.info("Fault injection flags reset to defaults (all disabled)");
    }

    private void set(String name, AtomicBoolean flag, boolean value) {
        boolean previous = flag.getAndSet(value);
        if (previous != value) {
            log.info("Fault '{}' {}", name, value ? "ENABLED" : "disabled");
        }
    }
}

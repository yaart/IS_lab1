package com.example.islab1.controller.api;

import com.example.islab1.admin.FaultInjectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/fault")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminFaultController {

    private final FaultInjectionService faults;

    @GetMapping
    public Map<String, Boolean> state() {
        return faults.snapshot();
    }

    @PostMapping("/storage-unavailable")
    public Map<String, Boolean> storageUnavailable(@RequestParam boolean enabled) {
        faults.setStorageUnavailable(enabled);
        return result("storageUnavailable", enabled);
    }

    @PostMapping("/after-prepare-error")
    public Map<String, Boolean> afterPrepareError(@RequestParam boolean enabled) {
        faults.setAfterPrepareError(enabled);
        return result("afterPrepareError", enabled);
    }

    @PostMapping("/db-failure")
    public Map<String, Boolean> dbFailure(@RequestParam boolean enabled) {
        faults.setDbFailure(enabled);
        return result("dbFailure", enabled);
    }

    @PostMapping("/storage-prepare-fail")
    public Map<String, Boolean> storagePrepareFail(@RequestParam boolean enabled) {
        faults.setStoragePrepareFail(enabled);
        return result("storagePrepareFail", enabled);
    }

    @PostMapping("/reset")
    public Map<String, Boolean> reset() {
        faults.reset();
        return faults.snapshot();
    }

    private Map<String, Boolean> result(String name, boolean enabled) {
        Map<String, Boolean> body = new LinkedHashMap<>(faults.snapshot());
        body.put("justChanged", enabled);
        body.put(name, enabled);
        return body;
    }
}

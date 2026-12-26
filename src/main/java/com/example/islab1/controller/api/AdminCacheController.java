package com.example.islab1.controller.api;

import com.example.islab1.cache.CacheStatisticsService;
import com.example.islab1.cache.CacheStatisticsSwitch;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/cache")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminCacheController {

    private final CacheStatisticsSwitch loggingSwitch;
    private final CacheStatisticsService statisticsService;

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, CacheStatisticsService.RegionSnapshot> snapshot = statisticsService.snapshot();
        List<Map<String, Object>> regions = new ArrayList<>();
        long totalHits = 0;
        long totalMisses = 0;
        long totalPuts = 0;
        for (Map.Entry<String, CacheStatisticsService.RegionSnapshot> entry : snapshot.entrySet()) {
            CacheStatisticsService.RegionSnapshot value = entry.getValue();
            totalHits += value.hits();
            totalMisses += value.misses();
            totalPuts += value.puts();
            Map<String, Object> region = new LinkedHashMap<>();
            region.put("region", entry.getKey());
            region.put("hits", value.hits());
            region.put("misses", value.misses());
            region.put("puts", value.puts());
            regions.add(region);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("loggingEnabled", loggingSwitch.isEnabled());
        body.put("totalHits", totalHits);
        body.put("totalMisses", totalMisses);
        body.put("totalPuts", totalPuts);
        body.put("regions", regions);
        return body;
    }

    @PostMapping("/logging")
    public Map<String, Object> toggleLogging(@RequestParam(required = false) Boolean enabled) {
        boolean value = enabled == null ? loggingSwitch.toggle() : enabled;
        if (enabled != null) {
            loggingSwitch.setEnabled(value);
        }
        return Map.of("loggingEnabled", loggingSwitch.isEnabled());
    }

    @PostMapping("/clear")
    public Map<String, Object> clear() {
        statisticsService.clear();
        return Map.of("cleared", true);
    }
}

package com.example.islab1.cache;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class CacheStatisticsAspect {

    private final CacheStatisticsSwitch loggingSwitch;
    private final CacheStatisticsService statisticsService;

    @Pointcut("@annotation(com.example.islab1.cache.LogCacheStatistics)")
    public void logCacheStatisticsMethod() {
    }

    @Around("logCacheStatisticsMethod() && @annotation(logCacheStatistics)")
    public Object around(ProceedingJoinPoint joinPoint, LogCacheStatistics logCacheStatistics) throws Throwable {
        if (!loggingSwitch.isEnabled()) {
            return joinPoint.proceed();
        }

        Map<String, CacheStatisticsService.RegionSnapshot> before = statisticsService.snapshot();
        long startedAt = System.nanoTime();
        boolean success = false;
        try {
            Object result = joinPoint.proceed();
            success = true;
            return result;
        } finally {
            long micros = (System.nanoTime() - startedAt) / 1_000;
            Map<String, CacheStatisticsService.RegionSnapshot> after = statisticsService.snapshot();
            logDeltas(label(joinPoint, logCacheStatistics), success, micros, before, after);
        }
    }

    private void logDeltas(String label, boolean success, long micros,
                           Map<String, CacheStatisticsService.RegionSnapshot> before,
                           Map<String, CacheStatisticsService.RegionSnapshot> after) {
        Map<String, String> deltas = new LinkedHashMap<>();
        long totalHits = 0;
        long totalMisses = 0;
        long totalPuts = 0;
        for (Map.Entry<String, CacheStatisticsService.RegionSnapshot> entry : after.entrySet()) {
            CacheStatisticsService.RegionSnapshot prev = before.get(entry.getKey());
            long hits = entry.getValue().hits() - (prev == null ? 0 : prev.hits());
            long misses = entry.getValue().misses() - (prev == null ? 0 : prev.misses());
            long puts = entry.getValue().puts() - (prev == null ? 0 : prev.puts());
            if (hits == 0 && misses == 0 && puts == 0) {
                continue;
            }
            totalHits += hits;
            totalMisses += misses;
            totalPuts += puts;
            deltas.put(shortRegion(entry.getKey()),
                    "hits=" + hits + ", misses=" + misses + ", puts=" + puts);
        }

        if (deltas.isEmpty()) {
            log.info("[L2-CACHE] {} ({} µs, {}): no L2 access", label, micros, success ? "ok" : "error");
            return;
        }
        log.info("[L2-CACHE] {} ({} µs, {}) total[hits={}, misses={}, puts={}] {}",
                label, micros, success ? "ok" : "error",
                totalHits, totalMisses, totalPuts, deltas);
    }

    private String label(ProceedingJoinPoint joinPoint, LogCacheStatistics annotation) {
        String explicit = annotation.value();
        if (explicit != null && !explicit.isBlank()) {
            return explicit;
        }
        return joinPoint.getSignature().toShortString();
    }

    private String shortRegion(String region) {
        int dot = region.lastIndexOf('.');
        return dot >= 0 ? region.substring(dot + 1) : region;
    }
}

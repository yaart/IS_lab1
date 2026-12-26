package com.example.islab1.cache;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
public class CacheStatisticsSwitch {

    private final AtomicBoolean enabled;

    public CacheStatisticsSwitch(
            @Value("${app.cache.statistics.logging-enabled:false}") boolean enabledByDefault) {
        this.enabled = new AtomicBoolean(enabledByDefault);
        log.info("L2 cache statistics logging is {} by default", enabledByDefault ? "ENABLED" : "DISABLED");
    }

    public boolean isEnabled() {
        return enabled.get();
    }

    public void setEnabled(boolean value) {
        boolean previous = enabled.getAndSet(value);
        if (previous != value) {
            log.info("L2 cache statistics logging {}", value ? "ENABLED" : "DISABLED");
        }
    }

    public boolean toggle() {
        boolean value = !enabled.get();
        setEnabled(value);
        return value;
    }
}

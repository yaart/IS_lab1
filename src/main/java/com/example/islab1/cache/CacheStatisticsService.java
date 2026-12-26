package com.example.islab1.cache;

import jakarta.persistence.EntityManagerFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.SessionFactory;
import org.hibernate.stat.CacheRegionStatistics;
import org.hibernate.stat.Statistics;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class CacheStatisticsService {

    private final ObjectProvider<EntityManagerFactory> entityManagerFactoryProvider;
    private volatile Statistics statistics;

    public Map<String, RegionSnapshot> snapshot() {
        Map<String, RegionSnapshot> result = new LinkedHashMap<>();
        Statistics stats = statistics();
        if (stats == null) {
            return result;
        }
        for (String region : stats.getSecondLevelCacheRegionNames()) {
            CacheRegionStatistics regionStats = stats.getCacheRegionStatistics(region);
            if (regionStats == null) {
                continue;
            }
            result.put(region, new RegionSnapshot(
                    regionStats.getHitCount(),
                    regionStats.getMissCount(),
                    regionStats.getPutCount()));
        }
        return result;
    }

    public void clear() {
        EntityManagerFactory emf = entityManagerFactoryProvider.getIfAvailable();
        if (emf == null) {
            return;
        }
        SessionFactory sessionFactory = emf.unwrap(SessionFactory.class);
        sessionFactory.getCache().evictAllRegions();
        sessionFactory.getStatistics().clear();
    }

    private Statistics statistics() {
        Statistics local = statistics;
        if (local != null) {
            return local;
        }
        synchronized (this) {
            if (statistics == null) {
                EntityManagerFactory emf = entityManagerFactoryProvider.getIfAvailable();
                if (emf == null) {
                    return null;
                }
                statistics = emf.unwrap(SessionFactory.class).getStatistics();
            }
            return statistics;
        }
    }

    public record RegionSnapshot(long hits, long misses, long puts) {
    }
}

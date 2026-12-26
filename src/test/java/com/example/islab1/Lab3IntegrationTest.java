package com.example.islab1;

import com.alibaba.druid.pool.DruidDataSource;
import com.example.islab1.admin.FaultInjectionService;
import com.example.islab1.cache.CacheStatisticsSwitch;
import com.example.islab1.imports.ImportOperation;
import com.example.islab1.imports.ImportOperationRepository;
import com.example.islab1.imports.ImportStatus;
import com.example.islab1.imports.StorageStatus;
import com.example.islab1.storage.StorageTransactionRecovery;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class Lab3IntegrationTest extends IntegrationTestSupport {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private FaultInjectionService faults;

    @Autowired
    private CacheStatisticsSwitch cacheStatisticsSwitch;

    @Autowired
    private StorageTransactionRecovery recovery;

    @Autowired
    private ImportOperationRepository importOperationRepository;

    @BeforeEach
    void cleanJournal() {
        jdbcTemplate.execute("TRUNCATE TABLE storage_transaction");
    }

    @AfterEach
    void resetFaults() {
        faults.reset();
        if (cacheStatisticsSwitch.isEnabled()) {
            cacheStatisticsSwitch.setEnabled(false);
        }
    }

    @Test
    void successfulImportStoresFileAndAllowsDownload() {
        ApiClient user1 = loginAs("user1");
        ApiClient.Response importResponse = user1.uploadJson("lab3-ok.json",
                importFileJson(List.of(importRow("ЛР3 Герой", 1.0, 1.0, null))), "application/json");
        assertEquals(200, importResponse.status(), importResponse.body());
        long importId = importResponse.json().get("importId").asLong();

        JsonNode detail = user1.get("/api/imports/" + importId).json();
        assertEquals("SUCCESS", detail.get("status").asText());
        assertEquals("STORED", detail.get("storageStatus").asText());
        assertTrue(detail.get("fileAvailable").asBoolean());

        ApiClient.Response file = user1.get("/api/imports/" + importId + "/file");
        assertEquals(200, file.status());
        assertTrue(file.body().contains("ЛР3 Герой"), file.body());
    }

    @Test
    void storageUnavailableDefersPromotionButFileStaysDownloadableAndRecovers() {
        ApiClient user1 = loginAs("user1");
        ApiClient admin = loginAs("admin");
        assertEquals(200, admin.postJson("/api/admin/fault/storage-unavailable?enabled=true", java.util.Map.of())
                .status());

        ApiClient.Response importResponse = user1.uploadJson("lab3-pending.json",
                importFileJson(List.of(importRow("ЛР3 Ожидание", 2.0, 2.0, null))), "application/json");
        assertEquals(200, importResponse.status(), importResponse.body());
        long importId = importResponse.json().get("importId").asLong();

        JsonNode detail = user1.get("/api/imports/" + importId).json();
        assertEquals("PENDING_STORAGE", detail.get("status").asText());
        assertEquals("PENDING", detail.get("storageStatus").asText());
        assertTrue(detail.get("fileAvailable").asBoolean());

        ApiClient.Response pendingFile = user1.get("/api/imports/" + importId + "/file");
        assertEquals(200, pendingFile.status());
        assertTrue(pendingFile.body().contains("ЛР3 Ожидание"));

        assertEquals(200, admin.postJson("/api/admin/fault/storage-unavailable?enabled=false", java.util.Map.of())
                .status());
        recovery.recover();

        JsonNode recovered = user1.get("/api/imports/" + importId).json();
        assertEquals("SUCCESS", recovered.get("status").asText());
        assertEquals("STORED", recovered.get("storageStatus").asText());
    }

    @Test
    void runtimeExceptionAfterPrepareAbortsBothResources() {
        ApiClient user1 = loginAs("user1");
        ApiClient admin = loginAs("admin");
        assertEquals(200, admin.postJson("/api/admin/fault/after-prepare-error?enabled=true", java.util.Map.of())
                .status());

        int before = countHumansInDb();
        ApiClient.Response response = user1.uploadJson("lab3-abort.json",
                importFileJson(List.of(importRow("ЛР3 Отказ", 3.0, 3.0, null))), "application/json");
        assertEquals(500, response.status(), response.body());
        long importId = response.json().get("importId").asLong();

        assertEquals(before, countHumansInDb());
        ImportOperation operation = importOperationRepository.findById(importId).orElseThrow();
        assertEquals(ImportStatus.FAILED, operation.getStatus());
        assertEquals(StorageStatus.ABORTED, operation.getStorageStatus());

        assertEquals(404, user1.get("/api/imports/" + importId + "/file").status());
    }

    @Test
    void storageVoteNoAbortsDatabaseTransaction() {
        ApiClient user1 = loginAs("user1");
        ApiClient admin = loginAs("admin");
        assertEquals(200, admin.postJson("/api/admin/fault/storage-prepare-fail?enabled=true", java.util.Map.of())
                .status());

        int before = countHumansInDb();
        ApiClient.Response response = user1.uploadJson("lab3-vote-no.json",
                importFileJson(List.of(importRow("ЛР3 Голос НО", 4.0, 4.0, null))), "application/json");
        assertEquals(500, response.status(), response.body());
        long importId = response.json().get("importId").asLong();
        assertEquals("FAILED", response.json().get("status").asText());

        assertEquals(before, countHumansInDb());
        ImportOperation operation = importOperationRepository.findById(importId).orElseThrow();
        assertEquals(ImportStatus.FAILED, operation.getStatus());
        assertEquals(StorageStatus.ABORTED, operation.getStorageStatus());
    }

    @Test
    void druidIsTheConnectionPool() {
        assertInstanceOf(DruidDataSource.class, dataSource);
    }

    @Test
    void adminCacheStatsAndLoggingToggleWork() {
        ApiClient user1 = loginAs("user1");
        ApiClient admin = loginAs("admin");

        user1.uploadJson("lab3-cache.json",
                importFileJson(List.of(importRow("ЛР3 Кэш", 5.0, 5.0, null))), "application/json");

        ApiClient.Response stats = admin.get("/api/admin/cache/stats");
        assertEquals(200, stats.status(), stats.body());
        assertTrue(stats.json().has("regions"));

        ApiClient.Response toggle = admin.postJson("/api/admin/cache/logging?enabled=true", java.util.Map.of());
        assertEquals(200, toggle.status());
        assertTrue(toggle.json().get("loggingEnabled").asBoolean());

        assertEquals(403, user1.get("/api/admin/cache/stats").status());
    }
}

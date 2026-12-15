package com.example.islab1;

import com.example.islab1.auth.AppUser;
import com.example.islab1.auth.AppUserRepository;
import com.example.islab1.config.StartupDataInitializer;
import com.example.islab1.imports.ImportOperation;
import com.example.islab1.imports.ImportOperationRepository;
import com.example.islab1.imports.ImportStatus;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ImportIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private ImportOperationRepository importOperationRepository;

    @Autowired
    private StartupDataInitializer startupDataInitializer;

    @Test
    void importHistoryRolesErrorsAndAtomicity() {
        ApiClient user1 = loginAs("user1");
        ApiClient user2 = loginAs("user2");
        ApiClient admin = loginAs("admin");

        // successful import: two rows reuse one car, third has no car
        List<java.util.Map<String, Object>> validRows = List.of(
                importRow("Импорт Один", 1.0, 1.0, "Lada Kalina"),
                importRow("Импорт Два", 2.0, 2.0, "  lada kalina "),
                importRow("Импорт Три", 3.0, 3.0, null));
        ApiClient.Response valid = user1.uploadJson("valid.json",
                importFileJson(validRows), "application/json");
        assertEquals(200, valid.status(), valid.body());
        JsonNode validJson = valid.json();
        long successImportId = validJson.get("importId").asLong();
        assertEquals("SUCCESS", validJson.get("status").asText());
        assertEquals(3, validJson.get("addedCount").asInt());
        assertEquals(3, countHumansInDb());
        assertEquals(1, countRows(jdbcTemplate, "car"));
        assertEquals(3, countRows(jdbcTemplate, "coordinates"));

        ApiClient.Response history = user1.get("/api/imports?page=0&size=10");
        assertEquals(200, history.status(), history.body());
        assertFalse(history.body().contains("passwordHash"));
        assertFalse(history.body().contains("$2"));
        JsonNode historyJson = history.json();
        assertEquals(1, historyJson.get("totalElements").asInt());
        JsonNode first = historyJson.get("content").get(0);
        assertEquals(successImportId, first.get("id").asLong());
        assertEquals("SUCCESS", first.get("status").asText());
        assertEquals("user1", first.get("username").asText());
        assertEquals(3, first.get("addedCount").asInt());
        assertEquals("valid.json", first.get("fileName").asText());

        // duplicate names inside one file: validation error, all-or-nothing, history kept
        List<java.util.Map<String, Object>> duplicateRows = List.of(
                importRow("Файловый Дубль", 4.0, 4.0, null),
                importRow("  файловый дубль ", 5.0, 5.0, null));
        ApiClient.Response duplicateInFile = user1.uploadJson("dup-file.json",
                importFileJson(duplicateRows), "application/json");
        assertEquals(400, duplicateInFile.status(), duplicateInFile.body());
        JsonNode dupJson = duplicateInFile.json();
        long dupImportId = dupJson.get("importId").asLong();
        assertEquals("FAILED", dupJson.get("status").asText());
        assertEquals(1, dupJson.get("totalErrors").asInt());
        assertEquals(2, dupJson.get("errors").get(0).get("row").asInt());
        assertEquals("name", dupJson.get("errors").get(0).get("field").asText());
        assertEquals(3, countHumansInDb());

        JsonNode dupDetail = user1.get("/api/imports/" + dupImportId).json();
        assertEquals("FAILED", dupDetail.get("status").asText());
        assertTrue(dupDetail.get("addedCount").isNull());
        assertEquals("user1", dupDetail.get("username").asText());
        assertNotNull(dupDetail.get("finishedAt").textValue());
        assertEquals(1, dupDetail.get("errors").size());

        // more than 100 errors: only first 100 returned, totalErrors keeps real count
        List<java.util.Map<String, Object>> manyErrors = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            manyErrors.add(importRow("Ошибка " + i, 999.0, 1.0, null));
        }
        ApiClient.Response tooMany = user1.uploadJson("many-errors.json",
                importFileJson(manyErrors), "application/json");
        assertEquals(400, tooMany.status(), tooMany.body());
        JsonNode tooManyJson = tooMany.json();
        long manyImportId = tooManyJson.get("importId").asLong();
        assertEquals(100, tooManyJson.get("errors").size());
        assertEquals(120, tooManyJson.get("totalErrors").asInt());
        assertEquals(3, countHumansInDb());
        JsonNode manyDetail = user1.get("/api/imports/" + manyImportId).json();
        assertEquals(100, manyDetail.get("errors").size());
        assertEquals(120, manyDetail.get("totalErrors").asInt());

        // duplicate with existing DB row: rollback rolls back the valid first row too
        List<java.util.Map<String, Object>> conflictRows = List.of(
                importRow("Атомарный Новый", 6.0, 6.0, null),
                importRow("  иМпОрТ оДиН ", 7.0, 7.0, null));
        ApiClient.Response conflict = user1.uploadJson("conflict.json",
                importFileJson(conflictRows), "application/json");
        assertEquals(409, conflict.status(), conflict.body());
        JsonNode conflictJson = conflict.json();
        long conflictImportId = conflictJson.get("importId").asLong();
        assertEquals("FAILED", conflictJson.get("status").asText());
        assertEquals(2, conflictJson.get("errors").get(0).get("row").asInt());
        assertEquals("name", conflictJson.get("errors").get(0).get("field").asText());
        assertEquals(3, countHumansInDb());
        Integer newCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM human_being WHERE lower(trim(name)) = 'атомарный новый'",
                Integer.class);
        assertEquals(0, newCount);

        // history persisted in REQUIRES_NEW even though the import transaction rolled back
        JsonNode conflictDetail = user1.get("/api/imports/" + conflictImportId).json();
        assertEquals("FAILED", conflictDetail.get("status").asText());
        assertTrue(conflictDetail.get("addedCount").isNull());
        assertEquals(1, conflictDetail.get("errors").size());

        // invalid UTF-8 is rejected and recorded
        byte[] invalidUtf8 = {(byte) 0xC3, (byte) 0x28};
        ApiClient.Response badUtf8 = user1.upload("bad-utf8.json", invalidUtf8, "application/json");
        assertEquals(400, badUtf8.status(), badUtf8.body());
        long badUtf8Id = badUtf8.json().get("importId").asLong();
        assertEquals("FAILED", user1.get("/api/imports/" + badUtf8Id).json().get("status").asText());

        // wrong content type is rejected without creating history
        int historyBefore = countRows(jdbcTemplate, "import_operation");
        ApiClient.Response wrongType = user1.uploadJson("valid.json",
                importFileJson(validRows), "text/plain");
        assertEquals(415, wrongType.status(), wrongType.body());
        assertEquals(historyBefore, countRows(jdbcTemplate, "import_operation"));

        // oversized file is rejected
        byte[] huge = ("{\"humans\":[]}" + " ".repeat(10 * 1024 * 1024 + 128))
                .getBytes(StandardCharsets.UTF_8);
        ApiClient.Response tooLarge = user1.upload("huge.json", huge, "application/json");
        assertEquals(413, tooLarge.status(), tooLarge.body());

        // history is role-filtered: USER sees own, ADMIN sees all, foreign detail is 403
        JsonNode user1History = user1.get("/api/imports?page=0&size=50").json();
        int user1Total = user1History.get("totalElements").asInt();
        assertTrue(user1Total >= 5);
        assertEquals(0, user2.get("/api/imports?page=0&size=50").json().get("totalElements").asInt());
        ApiClient.Response foreignDetail = user2.get("/api/imports/" + successImportId);
        assertEquals(403, foreignDetail.status(), foreignDetail.body());

        JsonNode adminHistory = admin.get("/api/imports?page=0&size=50").json();
        assertEquals(user1Total, adminHistory.get("totalElements").asInt());
        assertFalse(adminHistory.toString().contains("passwordHash"));
        ApiClient.Response adminDetail = admin.get("/api/imports/" + successImportId);
        assertEquals(200, adminDetail.status(), adminDetail.body());
        assertEquals("user1", adminDetail.json().get("username").asText());
    }

    @Test
    void previewValidatesJsonWithoutSideEffects() {
        ApiClient user1 = loginAs("user1");
        ApiClient anonymous = new ApiClient(port);
        String validJson = importFileJson(List.of(
                importRow("Предпросмотр Один", 1.0, 1.0, "Lada Kalina"),
                importRow("Предпросмотр Два", 2.0, 2.0, "  lada kalina ")));

        ApiClient.Response anonymousPreview = anonymous.previewJson(
                "preview.json", validJson, "application/json");
        assertEquals(401, anonymousPreview.status(), anonymousPreview.body());

        ApiClient.Response valid = user1.previewJson("preview.json", validJson, "application/json");
        assertEquals(200, valid.status(), valid.body());
        JsonNode validJsonNode = valid.json();
        assertTrue(validJsonNode.get("valid").asBoolean());
        assertEquals(2, validJsonNode.get("totalRows").asInt());
        assertEquals(2, validJsonNode.get("validRows").asInt());
        assertEquals(2, validJsonNode.get("addedCount").asInt());
        assertEquals(2, validJsonNode.get("rows").size());
        assertEquals("Предпросмотр Один", validJsonNode.get("rows").get(0).get("name").asText());
        assertEquals("Lada Kalina", validJsonNode.get("rows").get(0).get("carName").asText());
        assertEquals(0, validJsonNode.get("totalErrors").asInt());
        assertEquals(0, countHumansInDb());
        assertEquals(0, countRows(jdbcTemplate, "import_operation"));
        assertEquals(0, countRows(jdbcTemplate, "car"));
        assertEquals(0, countRows(jdbcTemplate, "coordinates"));

        ApiClient.Response broken = user1.previewJson("broken.json", "{\"humans\":[", "application/json");
        assertEquals(200, broken.status(), broken.body());
        JsonNode brokenJson = broken.json();
        assertFalse(brokenJson.get("valid").asBoolean());
        assertEquals(1, brokenJson.get("totalErrors").asInt());
        assertEquals(0, brokenJson.get("errors").get(0).get("row").asInt());
        assertEquals("file", brokenJson.get("errors").get(0).get("field").asText());
        assertTrue(brokenJson.get("message").asText().contains("Некорректный JSON"));
        assertEquals(0, countHumansInDb());
        assertEquals(0, countRows(jdbcTemplate, "import_operation"));

        java.util.Map<String, Object> badWeapon = importRow("Ошибка Оружия", 1.0, 1.0, null);
        badWeapon.put("weaponType", "LASER");
        String invalidRows = importFileJson(List.of(
                importRow("Ошибка Координаты", 999.0, 1.0, null),
                badWeapon));
        ApiClient.Response invalid = user1.previewJson("invalid.json", invalidRows, "application/json");
        assertEquals(200, invalid.status(), invalid.body());
        JsonNode invalidJson = invalid.json();
        assertFalse(invalidJson.get("valid").asBoolean());
        assertEquals(2, invalidJson.get("totalRows").asInt());
        assertEquals(0, invalidJson.get("validRows").asInt());
        assertEquals(0, invalidJson.get("addedCount").asInt());
        assertEquals(2, invalidJson.get("totalErrors").asInt());
        assertTrue(invalidJson.get("errors").findValuesAsText("field").contains("coordinates.x"));
        assertTrue(invalidJson.get("errors").findValuesAsText("field").contains("weaponType"));
        assertEquals(0, countRows(jdbcTemplate, "import_operation"));

        ApiClient.Response imported = user1.uploadJson("import-one.json",
                importFileJson(List.of(importRow("Занятое Имя", 3.0, 3.0, null))),
                "application/json");
        assertEquals(200, imported.status(), imported.body());
        int historyBefore = countRows(jdbcTemplate, "import_operation");
        ApiClient.Response conflict = user1.previewJson("conflict.json",
                importFileJson(List.of(importRow("  занятое имя ", 4.0, 4.0, null))),
                "application/json");
        assertEquals(200, conflict.status(), conflict.body());
        JsonNode conflictJson = conflict.json();
        assertFalse(conflictJson.get("valid").asBoolean());
        assertEquals(1, conflictJson.get("validRows").asInt());
        assertEquals(0, conflictJson.get("addedCount").asInt());
        assertEquals(1, conflictJson.get("totalErrors").asInt());
        assertEquals("name", conflictJson.get("errors").get(0).get("field").asText());
        assertEquals(historyBefore, countRows(jdbcTemplate, "import_operation"));
        assertEquals(1, countHumansInDb());

        ApiClient.Response wrongType = user1.previewJson("preview.json", validJson, "text/plain");
        assertEquals(415, wrongType.status(), wrongType.body());
        assertEquals(historyBefore, countRows(jdbcTemplate, "import_operation"));
    }

    @Test
    void staleInProgressImportIsMarkedFailedOnStartup() {
        AppUser user1 = appUserRepository.findByUsername("user1").orElseThrow();
        ImportOperation stale = importOperationRepository.saveAndFlush(ImportOperation.builder()
                .status(ImportStatus.IN_PROGRESS)
                .user(user1)
                .createdAt(LocalDateTime.now().minusMinutes(5))
                .fileName("interrupted.json")
                .build());

        startupDataInitializer.run(new DefaultApplicationArguments());

        ImportOperation reloaded = importOperationRepository.findById(stale.getId()).orElseThrow();
        assertEquals(ImportStatus.FAILED, reloaded.getStatus());
        assertNull(reloaded.getAddedCount());
        assertNotNull(reloaded.getFinishedAt());
        assertTrue(reloaded.getErrorMessage().contains("перезапущено"));
    }
}

package com.example.islab1;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CrudUniquenessVersionIntegrationTest extends IntegrationTestSupport {

    @Test
    void uniquenessVersionAndReferenceProtectionWorkTogether() {
        ApiClient user = loginAs("user1");

        // create canonicalizes name and starts at version 0
        ApiClient.Response created1 = user.postJson("/api/human-beings",
                humanPayload("  Герой Альфа  ", 1.5, 2.5, "Lada Kalina"));
        assertEquals(201, created1.status(), created1.body());
        JsonNode human1 = created1.json();
        int id1 = human1.get("id").asInt();
        assertEquals("Герой Альфа", human1.get("name").asText());
        assertEquals(0, human1.get("version").asLong());
        long carId = human1.get("car").get("id").asLong();
        long coordinatesId = human1.get("coordinates").get("id").asLong();

        // duplicate name: case-insensitive + trimmed
        ApiClient.Response duplicate = user.postJson("/api/human-beings",
                humanPayload("  герой альфа  ", 3.0, 4.0, null));
        assertEquals(409, duplicate.status(), duplicate.body());
        assertEquals("DUPLICATE_NAME", duplicate.json().get("code").asText());
        assertEquals(1, countHumansInDb());

        // same car name (different case/spaces) is reused, not duplicated
        ApiClient.Response created2 = user.postJson("/api/human-beings",
                humanPayload("Герой Бета", 5.0, 6.0, "  lada kalina  "));
        assertEquals(201, created2.status(), created2.body());
        JsonNode human2 = created2.json();
        int id2 = human2.get("id").asInt();
        assertEquals(carId, human2.get("car").get("id").asLong());
        assertEquals(1, countRows(jdbcTemplate, "car"));

        // update requires current version and increments exactly once
        Map<String, Object> update1 = humanPayload("Герой Альфа", 1.5, 2.5, "Lada Kalina");
        update1.put("impactSpeed", 22.5);
        update1.put("version", 0);
        ApiClient.Response updated1 = user.putJson("/api/human-beings/" + id1, update1);
        assertEquals(200, updated1.status(), updated1.body());
        assertEquals(1, updated1.json().get("version").asLong());
        assertEquals(22.5, updated1.json().get("impactSpeed").asDouble(), 0.0001);

        // stale version and missing version are rejected with 409
        ApiClient.Response staleUpdate = user.putJson("/api/human-beings/" + id1, update1);
        assertEquals(409, staleUpdate.status(), staleUpdate.body());
        assertEquals("STALE_OBJECT", staleUpdate.json().get("code").asText());

        Map<String, Object> noVersion = humanPayload("Герой Альфа", 1.5, 2.5, "Lada Kalina");
        ApiClient.Response missingVersion = user.putJson("/api/human-beings/" + id1, noVersion);
        assertEquals(409, missingVersion.status(), missingVersion.body());
        assertEquals("STALE_OBJECT", missingVersion.json().get("code").asText());

        // update to another object's name is rejected without changing state/version
        Map<String, Object> rename = humanPayload("герой бета", 1.5, 2.5, "Lada Kalina");
        rename.put("version", 1);
        ApiClient.Response renameConflict = user.putJson("/api/human-beings/" + id1, rename);
        assertEquals(409, renameConflict.status(), renameConflict.body());
        assertEquals("DUPLICATE_NAME", renameConflict.json().get("code").asText());
        JsonNode unchanged = user.get("/api/human-beings/" + id1).json();
        assertEquals("Герой Альфа", unchanged.get("name").asText());
        assertEquals(1, unchanged.get("version").asLong());

        // own name in different case is allowed
        Map<String, Object> selfRename = humanPayload("ГЕРОЙ БЕТА", 5.0, 6.0, "Lada Kalina");
        selfRename.put("version", 0);
        ApiClient.Response selfRenameResp = user.putJson("/api/human-beings/" + id2, selfRename);
        assertEquals(200, selfRenameResp.status(), selfRenameResp.body());
        assertEquals("ГЕРОЙ БЕТА", selfRenameResp.json().get("name").asText());
        assertEquals(1, selfRenameResp.json().get("version").asLong());

        // deletion of object referenced through shared car/coordinates is blocked
        ApiClient.Response deleteShared = user.delete("/api/human-beings/" + id2 + "?version=1");
        assertEquals(400, deleteShared.status(), deleteShared.body());
        assertTrue(deleteShared.json().get("message").asText().contains("используется другими объектами"));

        // shared coordinates check (update above created fresh coordinates for human1)
        long currentCoordinatesId = user.get("/api/human-beings/" + id1).json()
                .get("coordinates").get("id").asLong();
        Map<String, Object> withExistingCoords = humanPayload("Герой Гамма", null, null, "Lada Kalina");
        withExistingCoords.put("coordinates", Map.of("existingId", currentCoordinatesId));
        ApiClient.Response created3 = user.postJson("/api/human-beings", withExistingCoords);
        assertEquals(201, created3.status(), created3.body());
        int id3 = created3.json().get("id").asInt();
        ApiClient.Response deleteCoordsShared = user.delete("/api/human-beings/" + id3 + "?version=0");
        assertEquals(400, deleteCoordsShared.status(), deleteCoordsShared.body());
        assertTrue(deleteCoordsShared.json().get("message").asText().contains("координаты"),
                deleteCoordsShared.body());

        // delete checks version, then succeeds for an unreferenced object
        ApiClient.Response created4 = user.postJson("/api/human-beings",
                humanPayload("Удаляемый Герой", 7.0, 8.0, null));
        assertEquals(201, created4.status(), created4.body());
        int id4 = created4.json().get("id").asInt();

        ApiClient.Response deleteNoVersion = user.delete("/api/human-beings/" + id4);
        assertEquals(409, deleteNoVersion.status(), deleteNoVersion.body());
        assertEquals("STALE_OBJECT", deleteNoVersion.json().get("code").asText());

        ApiClient.Response deleteStale = user.delete("/api/human-beings/" + id4 + "?version=99");
        assertEquals(409, deleteStale.status(), deleteStale.body());
        assertEquals("STALE_OBJECT", deleteStale.json().get("code").asText());

        ApiClient.Response deleted = user.delete("/api/human-beings/" + id4 + "?version=0");
        assertEquals(204, deleted.status(), deleted.body());
        assertEquals(404, user.get("/api/human-beings/" + id4).status());

        // special operation still works: transfer real heroes without car to Lada Kalina
        Map<String, Object> heroWithoutCar = humanPayload("Герой Без Машины", 9.0, 9.0, null);
        ApiClient.Response created5 = user.postJson("/api/human-beings", heroWithoutCar);
        assertEquals(201, created5.status(), created5.body());
        ApiClient.Response transfer = user.postJson("/api/special-operations/transfer-heroes-to-lada", Map.of());
        assertEquals(200, transfer.status(), transfer.body());
        assertEquals(1, transfer.json().get("transferredCount").asInt());
        JsonNode transferred = user.get("/api/human-beings/" + created5.json().get("id").asInt()).json();
        assertEquals("Lada Kalina", transferred.get("car").get("name").asText());
        assertEquals(carId, transferred.get("car").get("id").asLong());
    }
}

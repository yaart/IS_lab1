package com.example.islab1;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.*;

class ConcurrencyIntegrationTest extends IntegrationTestSupport {

    private <T> List<T> runConcurrently(int threads, IntFunction<T> action) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(30, TimeUnit.SECONDS));
                    return action.apply(index);
                }));
            }
            assertTrue(ready.await(30, TimeUnit.SECONDS));
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(90, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private List<ApiClient> loginClients(int count, String username) {
        List<ApiClient> clients = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            clients.add(loginAs(username));
        }
        return clients;
    }

    @Test
    void concurrentCreateWithSameNameCreatesExactlyOneRow() throws Exception {
        int threads = 8;
        List<ApiClient> clients = loginClients(threads, "user1");
        List<ApiClient.Response> responses = runConcurrently(threads,
                i -> clients.get(i).postJson("/api/human-beings",
                        humanPayload("Гонка Имени", 1.0 + i, 1.0, null)));

        long created = responses.stream().filter(r -> r.status() == 201).count();
        long conflicts = responses.stream().filter(r -> r.status() == 409).count();
        assertEquals(1, created, "Responses: " + responses);
        assertEquals(threads - 1, conflicts, "Responses: " + responses);
        for (ApiClient.Response response : responses) {
            if (response.status() == 409) {
                String code = response.json().get("code").asText();
                assertTrue(code.equals("DUPLICATE_NAME") || code.equals("SERIALIZATION_CONFLICT"),
                        "Unexpected conflict code: " + response.body());
            }
        }
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM human_being WHERE lower(trim(name)) = 'гонка имени'",
                Integer.class);
        assertEquals(1, count);
    }

    @Test
    void concurrentCreateWithSameCarNameReusesSingleCar() throws Exception {
        int threads = 6;
        List<ApiClient> clients = loginClients(threads, "user1");
        List<ApiClient.Response> responses = runConcurrently(threads,
                i -> clients.get(i).postJson("/api/human-beings",
                        humanPayload("Гонка Машины " + i, 10.0 + i, 2.0, "Одна Машина")));

        for (ApiClient.Response response : responses) {
            assertEquals(201, response.status(), response.body());
        }
        assertEquals(threads, countHumansInDb());
        assertEquals(1, countRows(jdbcTemplate, "car"));
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM human_being WHERE car_id IS NOT NULL", Integer.class);
        assertEquals(threads, count);
    }

    @Test
    void concurrentUpdateWithSameVersionHasSingleWinner() throws Exception {
        ApiClient owner = loginAs("user1");
        ApiClient.Response created = owner.postJson("/api/human-beings",
                humanPayload("Конкурентное Обновление", 3.0, 3.0, null));
        assertEquals(201, created.status(), created.body());
        int id = created.json().get("id").asInt();

        int threads = 6;
        List<ApiClient> clients = loginClients(threads, "user1");
        List<ApiClient.Response> responses = runConcurrently(threads, i -> {
            Map<String, Object> payload = humanPayload("Конкурентное Обновление", 3.0, 3.0, null);
            payload.put("impactSpeed", 100.0 + i);
            payload.put("version", 0);
            return clients.get(i).putJson("/api/human-beings/" + id, payload);
        });

        List<ApiClient.Response> winners = responses.stream().filter(r -> r.status() == 200).toList();
        long stale = responses.stream().filter(r -> r.status() == 409
                && "STALE_OBJECT".equals(r.json().get("code").asText())).count();
        assertEquals(1, winners.size(), "Responses: " + responses);
        assertEquals(threads - 1, stale, "Responses: " + responses);

        JsonNode latest = owner.get("/api/human-beings/" + id).json();
        assertEquals(1, latest.get("version").asLong());
        assertEquals(winners.get(0).json().get("impactSpeed").asDouble(),
                latest.get("impactSpeed").asDouble(), 0.0001);
    }

    @Test
    void concurrentDeleteWithSameVersionDeletesOnce() throws Exception {
        ApiClient owner = loginAs("user1");
        ApiClient.Response created = owner.postJson("/api/human-beings",
                humanPayload("Конкурентное Удаление", 4.0, 4.0, null));
        assertEquals(201, created.status(), created.body());
        int id = created.json().get("id").asInt();

        int threads = 6;
        List<ApiClient> clients = loginClients(threads, "user1");
        List<ApiClient.Response> responses = runConcurrently(threads,
                i -> clients.get(i).delete("/api/human-beings/" + id + "?version=0"));

        long deleted = responses.stream().filter(r -> r.status() == 204).count();
        long notFound = responses.stream().filter(r -> r.status() == 404).count();
        assertEquals(1, deleted, "Responses: " + responses);
        assertEquals(threads - 1, notFound, "Responses: " + responses);
        assertEquals(0, countHumansInDb());
    }

    @Test
    void concurrentImportOfSameFileKeepsAllOrNothingAndHistory() throws Exception {
        int threads = 2;
        List<ApiClient> clients = loginClients(threads, "user1");
        String json = importFileJson(List.of(
                importRow("Импорт Гонка Один", 1.0, 1.0, "Lada Kalina"),
                importRow("Импорт Гонка Два", 2.0, 2.0, "Lada Kalina")));

        List<ApiClient.Response> responses = runConcurrently(threads,
                i -> clients.get(i).uploadJson("race.json", json, "application/json"));

        long success = responses.stream().filter(r -> r.status() == 200).count();
        long conflict = responses.stream().filter(r -> r.status() == 409).count();
        assertEquals(1, success, "Responses: " + responses);
        assertEquals(threads - 1, conflict, "Responses: " + responses);
        assertEquals(2, countHumansInDb());
        assertEquals(1, countRows(jdbcTemplate, "car"));

        assertEquals(threads, countRows(jdbcTemplate, "import_operation"));
        Integer successOps = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM import_operation WHERE status = 'SUCCESS' AND added_count = 2",
                Integer.class);
        Integer failedOps = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM import_operation WHERE status = 'FAILED' AND added_count IS NULL",
                Integer.class);
        assertEquals(1, successOps);
        assertEquals(threads - 1, failedOps);
    }
}

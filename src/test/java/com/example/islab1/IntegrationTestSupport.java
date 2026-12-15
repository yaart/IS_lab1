package com.example.islab1;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class IntegrationTestSupport {

    protected static final ObjectMapper MAPPER = new ObjectMapper();

    @LocalServerPort
    protected int port;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute(
                "TRUNCATE TABLE import_operation, human_being, car, coordinates RESTART IDENTITY CASCADE");
    }

    protected ApiClient loginAs(String username) {
        ApiClient client = new ApiClient(port);
        String password = username.startsWith("admin") ? "admin123" : "user123";
        ApiClient.Response response = client.login(username, password);
        assertEquals(200, response.status(), "Login failed: " + response.body());
        return client;
    }

    protected static Map<String, Object> humanPayload(String name, Object x, Object y, String carName) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", name);
        Map<String, Object> coordinates = new LinkedHashMap<>();
        coordinates.put("x", x);
        coordinates.put("y", y);
        payload.put("coordinates", coordinates);
        payload.put("realHero", true);
        payload.put("hasToothpick", false);
        if (carName == null) {
            payload.put("car", null);
        } else {
            Map<String, Object> car = new LinkedHashMap<>();
            car.put("name", carName);
            payload.put("car", car);
        }
        payload.put("mood", "CALM");
        payload.put("impactSpeed", 10.5);
        payload.put("weaponType", "PISTOL");
        return payload;
    }

    protected static List<Map<String, Object>> importRows(int count, java.util.function.IntFunction<Map<String, Object>> rowFactory) {
        List<Map<String, Object>> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            rows.add(rowFactory.apply(i));
        }
        return rows;
    }

    protected static Map<String, Object> importRow(String name, Object x, Object y, String carName) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", name);
        Map<String, Object> coordinates = new LinkedHashMap<>();
        coordinates.put("x", x);
        coordinates.put("y", y);
        row.put("coordinates", coordinates);
        row.put("realHero", true);
        row.put("hasToothpick", false);
        if (carName == null) {
            row.put("car", null);
        } else {
            Map<String, Object> car = new LinkedHashMap<>();
            car.put("name", carName);
            row.put("car", car);
        }
        row.put("mood", "CALM");
        row.put("impactSpeed", 10.5);
        row.put("weaponType", "PISTOL");
        return row;
    }

    protected static String importFileJson(List<Map<String, Object>> rows) {
        try {
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("humans", rows);
            return MAPPER.writeValueAsString(root);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    protected static int countRows(JdbcTemplate jdbcTemplate, String table) {
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
    }

    protected int countHumansInDb() {
        return countRows(jdbcTemplate, "human_being");
    }

    protected static JsonNode json(String body) {
        try {
            return MAPPER.readTree(body);
        } catch (Exception ex) {
            throw new AssertionError("Not JSON: " + body, ex);
        }
    }
}

package com.example.islab1;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuthIntegrationTest extends IntegrationTestSupport {

    @Test
    void apiRequiresAuthenticationAndUsesSessionCookie() {
        ApiClient anonymous = new ApiClient(port);
        assertEquals(401, anonymous.get("/api/human-beings").status());
        assertEquals(401, anonymous.get("/api/imports").status());
        assertEquals(401, anonymous.get("/api/auth/me").status());

        // WebSocket/SockJS endpoint stays public
        ApiClient.Response wsInfo = anonymous.get("/ws/info");
        assertEquals(200, wsInfo.status(), wsInfo.body());

        ApiClient.Response badLogin = anonymous.login("user1", "wrong-password");
        assertEquals(401, badLogin.status());

        ApiClient.Response login = anonymous.login("user1", "user123");
        assertEquals(200, login.status(), login.body());
        JsonNode loginJson = login.json();
        assertEquals("user1", loginJson.get("username").asText());
        assertEquals("USER", loginJson.get("role").asText());
        assertFalse(login.body().contains("passwordHash"));
        assertFalse(login.body().contains("$2"));

        ApiClient.Response me = anonymous.get("/api/auth/me");
        assertEquals(200, me.status());
        assertEquals("user1", me.json().get("username").asText());

        ApiClient.Response logout = anonymous.postJson("/api/auth/logout", java.util.Map.of());
        assertEquals(204, logout.status());
        assertEquals(401, anonymous.get("/api/auth/me").status());

        ApiClient admin = new ApiClient(port);
        ApiClient.Response adminLogin = admin.login("admin", "admin123");
        assertEquals(200, adminLogin.status(), adminLogin.body());
        assertEquals("ADMIN", adminLogin.json().get("role").asText());
        assertFalse(adminLogin.body().contains("passwordHash"));
    }
}

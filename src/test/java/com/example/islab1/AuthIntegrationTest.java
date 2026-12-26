package com.example.islab1;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuthIntegrationTest extends IntegrationTestSupport {

    @Test
    void apiRequiresJwtAndReturnsTokenOnLogin() {
        ApiClient anonymous = new ApiClient(port);
        assertEquals(401, anonymous.get("/api/human-beings").status());
        assertEquals(401, anonymous.get("/api/imports").status());
        assertEquals(401, anonymous.get("/api/auth/me").status());

        // WebSocket/SockJS endpoint stays public
        ApiClient.Response wsInfo = anonymous.get("/ws/info");
        assertEquals(200, wsInfo.status(), wsInfo.body());

        ApiClient.Response badLogin = anonymous.login("user1", "wrong-password");
        assertEquals(401, badLogin.status());
        assertNull(anonymous.getToken());

        ApiClient.Response login = anonymous.login("user1", "user123");
        assertEquals(200, login.status(), login.body());
        JsonNode loginJson = login.json();
        assertFalse(loginJson.get("token").asText().isBlank(), "login must return a JWT");
        assertTrue(loginJson.get("expiresIn").asLong() > 0);
        JsonNode user = loginJson.get("user");
        assertEquals("user1", user.get("username").asText());
        assertEquals("USER", user.get("role").asText());
        assertFalse(login.body().contains("passwordHash"));
        assertFalse(login.body().contains("$2"));

        ApiClient.Response me = anonymous.get("/api/auth/me");
        assertEquals(200, me.status());
        assertEquals("user1", me.json().get("username").asText());

        // logout is client-side: the token is dropped and no longer accepted
        ApiClient.Response logout = anonymous.logout();
        assertEquals(204, logout.status());
        assertEquals(401, anonymous.get("/api/auth/me").status());

        // a bogus token is rejected
        ApiClient.Response forged = new ApiClient(port).withToken("not-a-real-token").get("/api/auth/me");
        assertEquals(401, forged.status());

        ApiClient admin = new ApiClient(port);
        ApiClient.Response adminLogin = admin.login("admin", "admin123");
        assertEquals(200, adminLogin.status(), adminLogin.body());
        assertEquals("ADMIN", adminLogin.json().get("user").get("role").asText());
        assertFalse(adminLogin.body().contains("passwordHash"));
    }
}

package com.example.islab1;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Small HTTP helper that keeps a JWT (one instance = one authenticated client).
 */
public class ApiClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final String baseUrl;
    private final HttpClient client;
    private volatile String token;

    public ApiClient(int port) {
        this.baseUrl = "http://localhost:" + port;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public Response login(String username, String password) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", username);
        body.put("password", password);
        Response response = postJson("/api/auth/login", body);
        if (response.status() == 200) {
            JsonNode json = response.json();
            JsonNode tokenNode = json.get("token");
            if (tokenNode != null && !tokenNode.isNull()) {
                this.token = tokenNode.asText();
            }
        }
        return response;
    }

    /**
     * Сервер не хранит сессий, поэтому logout — это просто выброс токена на клиенте.
     */
    public Response logout() {
        try {
            return postJson("/api/auth/logout", Map.of());
        } finally {
            this.token = null;
        }
    }

    public String getToken() {
        return token;
    }

    public ApiClient withToken(String token) {
        this.token = token;
        return this;
    }

    public Response get(String path) {
        return send("GET", path, null, null);
    }

    public Response delete(String path) {
        return send("DELETE", path, null, null);
    }

    public Response postJson(String path, Object payload) {
        return send("POST", path, json(payload), "application/json");
    }

    public Response putJson(String path, Object payload) {
        return send("PUT", path, json(payload), "application/json");
    }

    public Response uploadJson(String fileName, String json, String contentType) {
        return upload(fileName, json.getBytes(StandardCharsets.UTF_8), contentType);
    }

    public Response upload(String fileName, byte[] content, String contentType) {
        return uploadTo("/api/imports", fileName, content, contentType);
    }

    public Response previewJson(String fileName, String json, String contentType) {
        return preview(fileName, json.getBytes(StandardCharsets.UTF_8), contentType);
    }

    public Response preview(String fileName, byte[] content, String contentType) {
        return uploadTo("/api/imports/preview", fileName, content, contentType);
    }

    private Response uploadTo(String path, String fileName, byte[] content, String contentType) {
        String boundary = "----lab2test" + UUID.randomUUID();
        byte[] prefix = ("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n"
                + "Content-Type: " + contentType + "\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8);
        byte[] suffix = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream(prefix.length + content.length + suffix.length);
        out.writeBytes(prefix);
        out.writeBytes(content);
        out.writeBytes(suffix);
        return sendRaw("POST", path, out.toByteArray(),
                "multipart/form-data; boundary=" + boundary);
    }

    private Response send(String method, String path, String body, String contentType) {
        byte[] bytes = body == null ? null : body.getBytes(StandardCharsets.UTF_8);
        return sendRaw(method, path, bytes, contentType);
    }

    private Response sendRaw(String method, String path, byte[] body, String contentType) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(60));
        if (contentType != null) {
            builder.header("Content-Type", contentType);
        }
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            builder.method(method, HttpRequest.BodyPublishers.ofByteArray(body));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        try {
            HttpResponse<String> response = client.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Response(response.statusCode(), response.body());
        } catch (Exception ex) {
            throw new RuntimeException("HTTP " + method + " " + path + " failed", ex);
        }
    }

    private static String json(Object payload) {
        try {
            return MAPPER.writeValueAsString(payload);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Cannot serialize JSON", ex);
        }
    }

    public record Response(int status, String body) {
        public JsonNode json() {
            try {
                return MAPPER.readTree(body == null ? "" : body);
            } catch (Exception ex) {
                throw new AssertionError("Response is not valid JSON: " + body, ex);
            }
        }
    }
}

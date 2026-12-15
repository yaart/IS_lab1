package com.example.islab1;

import org.junit.jupiter.api.Test;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.springframework.web.socket.sockjs.client.SockJsClient;
import org.springframework.web.socket.sockjs.client.Transport;
import org.springframework.web.socket.sockjs.client.WebSocketTransport;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ImportWebSocketIntegrationTest extends IntegrationTestSupport {

    @Test
    void successfulImportSendsSingleBulkEventOverPublicWebSocket() throws Exception {
        // Connect WITHOUT any auth cookie: /ws must stay public.
        List<Transport> transports = List.of(new WebSocketTransport(new StandardWebSocketClient()));
        SockJsClient sockJsClient = new SockJsClient(transports);
        WebSocketStompClient stompClient = new WebSocketStompClient(sockJsClient);
        stompClient.setMessageConverter(new MappingJackson2MessageConverter());

        StompSession session = stompClient.connectAsync(
                        "http://localhost:" + port + "/ws",
                        new StompSessionHandlerAdapter() { })
                .get(10, TimeUnit.SECONDS);
        BlockingQueue<Map<String, Object>> events = new LinkedBlockingQueue<>();
        try {
            session.subscribe("/topic/entities", new StompFrameHandler() {
                @Override
                public Type getPayloadType(StompHeaders headers) {
                    return Map.class;
                }

                @Override
                public void handleFrame(StompHeaders headers, Object payload) {
                    if (payload instanceof Map<?, ?> map) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> typed = (Map<String, Object>) map;
                        events.add(typed);
                    }
                }
            });
            // give the simple broker time to register the subscription
            Thread.sleep(400);

            ApiClient user1 = loginAs("user1");
            String json = importFileJson(List.of(
                    importRow("WS Импорт Один", 1.0, 1.0, "Lada Kalina"),
                    importRow("WS Импорт Два", 2.0, 2.0, null)));
            ApiClient.Response response = user1.uploadJson("ws.json", json, "application/json");
            assertEquals(200, response.status(), response.body());
            long importId = response.json().get("importId").asLong();

            Map<String, Object> event = events.poll(10, TimeUnit.SECONDS);
            assertNotNull(event, "Expected bulk import WebSocket event");
            assertEquals("IMPORTED", event.get("changeType"));
            assertEquals(importId, ((Number) event.get("importId")).longValue());
            assertEquals(2, ((Number) event.get("count")).intValue());

            // Exactly one bulk event, no per-entity events for import.
            assertNull(events.poll(700, TimeUnit.MILLISECONDS),
                    "Import must emit exactly one bulk WebSocket event: " + events);
        } finally {
            if (session.isConnected()) {
                session.disconnect();
            }
            stompClient.stop();
        }
    }
}

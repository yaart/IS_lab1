package com.example.islab1.websocket;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Controller
@RequiredArgsConstructor
public class EditingController {

    private static final long TTL_MS = 20_000L;

    private final SimpMessagingTemplate messagingTemplate;

    private final Map<Integer, Map<String, Long>> editors = new ConcurrentHashMap<>();

    @MessageMapping("/editing")
    public void handleEditing(@Payload EditingMessage message) {
        if (message == null || message.getId() == null
                || message.getClientId() == null || message.getClientId().isBlank()) {
            return;
        }
        int id = message.getId();
        String clientId = message.getClientId();
        Map<String, Long> forEntity = editors.computeIfAbsent(id, k -> new ConcurrentHashMap<>());

        if (message.isEditing()) {
            forEntity.put(clientId, System.currentTimeMillis());
        } else {
            forEntity.remove(clientId);
        }

        messagingTemplate.convertAndSend("/topic/editing", refresh(id));
    }

    public EditingState state(Integer id) {
        return refresh(id);
    }

    private EditingState refresh(Integer id) {
        Map<String, Long> forEntity = editors.get(id);
        if (forEntity == null) {
            return new EditingState(id, List.of());
        }
        long now = System.currentTimeMillis();
        forEntity.entrySet().removeIf(e -> now - e.getValue() > TTL_MS);
        if (forEntity.isEmpty()) {
            editors.remove(id);
            return new EditingState(id, List.of());
        }
        return new EditingState(id, new ArrayList<>(forEntity.keySet()));
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EditingMessage {
        private Integer id;
        private String clientId;
        private boolean editing;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EditingState {
        private Integer id;
        private List<String> editors;
    }
}

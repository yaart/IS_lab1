package com.example.islab1.websocket;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class EntityChangePublisher {

    private final ApplicationEventPublisher publisher;

    public void publish(Integer id, ChangeType changeType) {
        publish(id, changeType, false);
    }

    public void publish(Integer id, ChangeType changeType, boolean specialOperation) {
        publisher.publishEvent(new EntityChangedEvent(id, changeType, specialOperation));
    }

    public void publishSpecialOperation(String action, List<Integer> ids) {
        publisher.publishEvent(new SpecialOperationEvent(action, List.copyOf(ids)));
    }

    public void publishBulkImport(Long importId, int count) {
        publisher.publishEvent(new BulkImportEvent(importId, count));
    }
}

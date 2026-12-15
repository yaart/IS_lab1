package com.example.islab1.websocket;

import java.util.List;

public record SpecialOperationEvent(String action, List<Integer> ids) {
}

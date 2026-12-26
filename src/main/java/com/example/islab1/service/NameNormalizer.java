package com.example.islab1.service;

import java.util.Locale;

public final class NameNormalizer {

    private NameNormalizer() {
    }

    public static String normalize(String raw) {
        String canonical = canonical(raw);
        return canonical == null ? null : canonical.toLowerCase(Locale.ROOT);
    }

    public static String canonical(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

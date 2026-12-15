package com.example.islab1.service;

import java.util.Locale;

public final class NameNormalizer {

    private NameNormalizer() {
    }

    /**
     * trim + lower(Locale.ROOT); blank strings are treated as absent (null).
     */
    public static String normalize(String raw) {
        String canonical = canonical(raw);
        return canonical == null ? null : canonical.toLowerCase(Locale.ROOT);
    }

    /**
     * trim; blank strings become null.
     */
    public static String canonical(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

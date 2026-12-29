package dev.laffey.randrop;

import java.util.Locale;

/**
 * Selects how random drops interact with vanilla drops.
 */
public enum DropStyle {
    EXTRA("extra"),
    REPLACE("replace");

    private final String id;

    DropStyle(String id) {
        this.id = id;
    }

    public String id() {
        return this.id;
    }

    /**
     * Parses a style id (case-insensitive, trimmed), or returns {@code null} if unknown.
     */
    public static DropStyle fromString(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (DropStyle style : values()) {
            if (style.id.equals(normalized)) {
                return style;
            }
        }
        return null;
    }
}

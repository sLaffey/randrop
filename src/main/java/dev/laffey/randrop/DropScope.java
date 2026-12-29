package dev.laffey.randrop;

import java.util.Locale;

/**
 * Selects which game objects can trigger a random drop.
 */
public enum DropScope {
    MOBS("mobs"),
    ENTITIES("entities"),
    ENTITIES_AND_BLOCKS("entities_and_blocks");

    private final String id;

    DropScope(String id) {
        this.id = id;
    }

    public String id() {
        return this.id;
    }

    /**
     * Parses a scope id (case-insensitive, trimmed), or returns {@code null} if unknown.
     */
    public static DropScope fromString(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (DropScope scope : values()) {
            if (scope.id.equals(normalized)) {
                return scope;
            }
        }
        return null;
    }
}

package dev.laffey.randrop;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Loads, sanitizes and persists {@code config/randrop.json}.
 *
 * <p>Published snapshots are treated as immutable: {@link #update(Consumer)}
 * copies the current snapshot, applies the mutator, sanitizes the copy and
 * publishes it before writing it to disk.</p>
 */
public final class RandDropConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("randrop.json");
    private static final Path TEMP_PATH = PATH.resolveSibling("randrop.json.tmp");
    private static final Path BROKEN_PATH = PATH.resolveSibling("randrop.json.broken");

    public static final double DEFAULT_DROP_CHANCE = 0.5D;
    public static final int DEFAULT_DROP_COUNT = 1;
    public static final int MIN_DROP_COUNT = 1;
    public static final int MAX_DROP_COUNT = 64;

    private static volatile Data data = new Data();

    private RandDropConfig() {
    }

    /**
     * Reloads the config file, keeping the current snapshot if the file is broken.
     *
     * @return {@code true} when the config was loaded (or created), {@code false}
     *         when the file was unreadable and the current config was kept
     */
    public static synchronized boolean reload() {
        if (!Files.isRegularFile(PATH)) {
            data = new Data();
            save();
            return true;
        }

        Data loaded;
        try (Reader reader = Files.newBufferedReader(PATH)) {
            JsonElement tree = JsonParser.parseReader(reader);
            if (tree == null || !tree.isJsonObject() || !hasValidFieldTypes(tree.getAsJsonObject())) {
                backupBroken(null);
                return false;
            }
            loaded = GSON.fromJson(tree, Data.class);
        } catch (IOException | JsonParseException | IllegalArgumentException exception) {
            backupBroken(exception);
            return false;
        }

        if (loaded == null) {
            backupBroken(null);
            return false;
        }

        Data before = copy(loaded);
        sanitize(loaded);
        data = loaded;
        if (!sameValues(before, loaded)) {
            save();
        }
        return true;
    }

    /** Rejects JSON values whose type does not match the config field, e.g. {@code "dropEnabled":"false"}. */
    private static boolean hasValidFieldTypes(JsonObject object) {
        for (String field : new String[]{"dropEnabled", "dropCopperOnly"}) {
            JsonElement element = object.get(field);
            if (element != null && !(element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean())) {
                return false;
            }
        }
        for (String field : new String[]{"dropScope", "dropStyle"}) {
            JsonElement element = object.get(field);
            if (element != null && !(element.isJsonPrimitive() && element.getAsJsonPrimitive().isString())) {
                return false;
            }
        }
        for (String field : new String[]{"dropChance", "dropCount"}) {
            JsonElement element = object.get(field);
            if (element != null && !(element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber())) {
                return false;
            }
        }
        for (String field : new String[]{"dropBlacklist", "dropWhitelist"}) {
            JsonElement element = object.get(field);
            if (element == null || element.isJsonNull()) {
                continue;
            }
            if (!element.isJsonArray()) {
                return false;
            }
            JsonArray array = element.getAsJsonArray();
            for (JsonElement entry : array) {
                if (!(entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString())) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Moves a broken config aside, keeps the current snapshot, and writes that
     * current snapshot back to the live path so a later reload or restart does
     * not silently fall back to defaults.
     */
    private static void backupBroken(Throwable cause) {
        try {
            Files.move(PATH, BROKEN_PATH, StandardCopyOption.REPLACE_EXISTING);
            if (cause != null) {
                RandDrop.LOGGER.warn("Failed to read {}, keeping current config; backed up broken file to {}",
                        PATH, BROKEN_PATH, cause);
            } else {
                RandDrop.LOGGER.warn("Failed to read {}, keeping current config; backed up broken file to {}",
                        PATH, BROKEN_PATH);
            }
        } catch (IOException | RuntimeException exception) {
            RandDrop.LOGGER.warn("Failed to read {}, keeping current config; could not back up broken file to {}",
                    PATH, BROKEN_PATH, exception);
        }
        save();
    }

    /** Sanitizes values into valid ranges and enums; also used by {@code /randrop set} and reload. */
    public static void sanitize(Data config) {
        DropScope scope = DropScope.fromString(config.dropScope);
        config.dropScope = (scope != null ? scope : DropScope.MOBS).id();

        DropStyle style = DropStyle.fromString(config.dropStyle);
        config.dropStyle = (style != null ? style : DropStyle.EXTRA).id();

        if (!Double.isFinite(config.dropChance)) {
            config.dropChance = DEFAULT_DROP_CHANCE;
        } else if (config.dropChance < 0.0D) {
            config.dropChance = 0.0D;
        } else if (config.dropChance > 1.0D) {
            config.dropChance = 1.0D;
        }
        config.dropCount = Math.clamp(config.dropCount, MIN_DROP_COUNT, MAX_DROP_COUNT);
        config.dropBlacklist = sanitizeIdList(config.dropBlacklist);
        config.dropWhitelist = sanitizeIdList(config.dropWhitelist);
    }

    /** Trims, parses and deduplicates item id entries, dropping entries that are not valid identifiers. */
    private static String[] sanitizeIdList(String[] source) {
        if (source == null || source.length == 0) {
            return new String[0];
        }
        Set<String> cleaned = new LinkedHashSet<>();
        for (String entry : source) {
            if (entry == null) {
                continue;
            }
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Identifier id = Identifier.tryParse(trimmed);
            if (id == null) {
                continue;
            }
            cleaned.add(id.toString());
        }
        return cleaned.toArray(new String[0]);
    }

    /** Resolves the configured drop scope, falling back to {@link DropScope#MOBS} for unknown values. */
    public static DropScope scope(Data config) {
        DropScope parsed = DropScope.fromString(config.dropScope);
        return parsed != null ? parsed : DropScope.MOBS;
    }

    /** Resolves the configured drop style, falling back to {@link DropStyle#EXTRA} for unknown values. */
    public static DropStyle style(Data config) {
        DropStyle parsed = DropStyle.fromString(config.dropStyle);
        return parsed != null ? parsed : DropStyle.EXTRA;
    }

    /** Writes the current snapshot atomically, never truncating the live file on failure. */
    public static synchronized void save() {
        try {
            Files.createDirectories(PATH.getParent());
            Data snapshot = data;
            try (Writer writer = Files.newBufferedWriter(TEMP_PATH)) {
                GSON.toJson(snapshot, writer);
            }
            try {
                Files.move(TEMP_PATH, PATH, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(TEMP_PATH, PATH, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException exception) {
            try {
                Files.deleteIfExists(TEMP_PATH);
            } catch (IOException deleteException) {
                exception.addSuppressed(deleteException);
            }
            RandDrop.LOGGER.warn("Failed to write {}", PATH, exception);
        }
    }

    /** Returns the current snapshot; callers must not mutate it. */
    public static Data get() {
        return data;
    }

    /**
     * Copies the current snapshot, applies the mutator, sanitizes the copy and
     * publishes it before saving.
     */
    public static synchronized void update(Consumer<Data> mutator) {
        Data next = copy(data);
        mutator.accept(next);
        sanitize(next);
        data = next;
        save();
    }

    /** Creates an independent copy of the given config snapshot. */
    public static Data copy(Data source) {
        Data copy = new Data();
        copy.dropEnabled = source.dropEnabled;
        copy.dropCopperOnly = source.dropCopperOnly;
        copy.dropScope = source.dropScope;
        copy.dropStyle = source.dropStyle;
        copy.dropChance = source.dropChance;
        copy.dropCount = source.dropCount;
        copy.dropBlacklist = source.dropBlacklist == null ? new String[0] : source.dropBlacklist.clone();
        copy.dropWhitelist = source.dropWhitelist == null ? new String[0] : source.dropWhitelist.clone();
        return copy;
    }

    private static boolean sameValues(Data left, Data right) {
        return left.dropEnabled == right.dropEnabled
                && left.dropCopperOnly == right.dropCopperOnly
                && Objects.equals(left.dropScope, right.dropScope)
                && Objects.equals(left.dropStyle, right.dropStyle)
                && Double.compare(left.dropChance, right.dropChance) == 0
                && left.dropCount == right.dropCount
                && java.util.Arrays.equals(left.dropBlacklist, right.dropBlacklist)
                && java.util.Arrays.equals(left.dropWhitelist, right.dropWhitelist);
    }

    public static final class Data {
        /** Whether random drops are active. */
        public boolean dropEnabled = true;
        /** Whether the random drop pool is restricted to vanilla copper items. */
        public boolean dropCopperOnly = false;
        /** Drop scope id: {@code mobs}, {@code entities} or {@code entities_and_blocks}. */
        public String dropScope = DropScope.MOBS.id();
        /** Drop style id: {@code extra} or {@code replace}. */
        public String dropStyle = DropStyle.EXTRA.id();
        /** Probability of an extra random drop (0..1). */
        public double dropChance = DEFAULT_DROP_CHANCE;
        /** Number of items dropped per random drop (1..64). */
        public int dropCount = DEFAULT_DROP_COUNT;
        /** Item ids excluded from the random drop pool. */
        public String[] dropBlacklist = new String[0];
        /** When non-empty, only these item ids are drawn from. */
        public String[] dropWhitelist = new String[0];
    }
}

package dev.laffey.randrop;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tracks item entities spawned by non-living entities before their removal so
 * a replace-style drop can discard them, and carries the per-thread context
 * used while vanilla drop paths run.
 */
public final class EntityDropTracker {
    private static final Map<Entity, List<Recorded>> RECORDED = new WeakHashMap<>();
    /**
     * Only drops generated shortly before the entity is removed belong to the
     * destruction itself; older ones must survive a replace-style drop.
     */
    private static final long RECORD_WINDOW_TICKS = 20L;
    private static final ThreadLocal<Deque<Entity>> CONTAINER_SOURCES = new ThreadLocal<>();
    private static final ThreadLocal<Entity> DEATH_SUPPRESSED_ENTITY = new ThreadLocal<>();

    private EntityDropTracker() {
    }

    public static synchronized void record(Entity source, ItemEntity item, long gameTime) {
        if (source == null || item == null) {
            return;
        }
        RECORDED.computeIfAbsent(source, key -> new ArrayList<>()).add(new Recorded(item, gameTime));
    }

    public static synchronized void discardRecorded(Entity source, long gameTime) {
        List<Recorded> items = RECORDED.remove(source);
        if (items == null) {
            return;
        }
        for (Recorded recorded : items) {
            if (gameTime - recorded.time() <= RECORD_WINDOW_TICKS && !recorded.item().isRemoved()) {
                recorded.item().discard();
            }
        }
    }

    public static synchronized void clearRecorded(Entity source) {
        if (source != null) {
            RECORDED.remove(source);
        }
    }

    public static void pushContainerSource(Entity entity) {
        if (entity == null) {
            return;
        }
        Deque<Entity> stack = CONTAINER_SOURCES.get();
        if (stack == null) {
            stack = new ArrayDeque<>();
            CONTAINER_SOURCES.set(stack);
        }
        stack.push(entity);
    }

    public static void popContainerSource() {
        Deque<Entity> stack = CONTAINER_SOURCES.get();
        if (stack == null) {
            return;
        }
        if (!stack.isEmpty()) {
            stack.pop();
        }
        if (stack.isEmpty()) {
            CONTAINER_SOURCES.remove();
        }
    }

    public static Entity currentContainerSource() {
        Deque<Entity> stack = CONTAINER_SOURCES.get();
        return stack == null ? null : stack.peek();
    }

    public static Entity pushDeathSuppression(Entity entity) {
        Entity previous = DEATH_SUPPRESSED_ENTITY.get();
        DEATH_SUPPRESSED_ENTITY.set(entity);
        return previous;
    }

    public static void popDeathSuppression(Entity previous) {
        if (previous == null) {
            DEATH_SUPPRESSED_ENTITY.remove();
        } else {
            DEATH_SUPPRESSED_ENTITY.set(previous);
        }
    }

    public static boolean isDeathSuppressed(Entity entity) {
        return entity != null && DEATH_SUPPRESSED_ENTITY.get() == entity;
    }

    public static boolean isDeathSuppressionActive() {
        return DEATH_SUPPRESSED_ENTITY.get() != null;
    }

    private record Recorded(ItemEntity item, long time) {
    }
}

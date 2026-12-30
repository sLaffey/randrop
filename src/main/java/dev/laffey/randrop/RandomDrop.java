package dev.laffey.randrop;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Core random-drop logic shared by the mixins.
 *
 * <p>All decisions use the current {@link RandDropConfig.Data} snapshot and
 * the server-side game rules. Generated items are inserted directly through
 * {@link ServerLevel#addFreshEntity} with {@link #GENERATED_TAG} so they never
 * pass through the intercepted vanilla generation methods.</p>
 */
public final class RandomDrop {
    public static final String GENERATED_TAG = "randrop_generated";
    public static final String SUPPRESSED_TAG = "randrop_drop_suppressed";

    private static volatile PoolCache cache = new PoolCache(null, new String[0], new String[0], false, List.of());

    private RandomDrop() {
    }

    public record LivingPlan(boolean replace, boolean spawnRandom) {
        public static final LivingPlan NONE = new LivingPlan(false, false);
    }

    /** Rolls the extra-style chance; 0 and 1 are exact boundaries and NaN never hits. */
    public static boolean rollDrop(double chance, RandomSource random) {
        if (!(chance > 0.0D)) {
            return false;
        }
        if (chance >= 1.0D) {
            return true;
        }
        return random.nextDouble() < chance;
    }

    /** Picks one item uniformly from the pool, or {@code null} when it is empty. */
    public static Item pickItem(List<Item> pool, RandomSource random) {
        if (pool.isEmpty()) {
            return null;
        }
        return pool.get(random.nextInt(pool.size()));
    }

    /**
     * Builds the drop pool from a config snapshot: when {@code dropCopperOnly}
     * is enabled the fixed vanilla copper list is returned and the whitelist
     * and blacklist are ignored; otherwise every registered item except air,
     * restricted to resolvable whitelist entries whenever the whitelist is
     * non-empty, then filtered by the blacklist.
     */
    public static List<Item> buildPool(RandDropConfig.Data config) {
        if (config.dropCopperOnly) {
            return CopperItems.items();
        }
        boolean whitelistActive = config.dropWhitelist != null && config.dropWhitelist.length > 0;
        Set<Item> whitelist = resolveItems(config.dropWhitelist);
        Set<Item> blacklist = resolveItems(config.dropBlacklist);
        List<Item> pool = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) {
                continue;
            }
            if (whitelistActive && !whitelist.contains(item)) {
                continue;
            }
            if (blacklist.contains(item)) {
                continue;
            }
            pool.add(item);
        }
        return List.copyOf(pool);
    }

    private static Set<Item> resolveItems(String[] ids) {
        Set<Item> items = new LinkedHashSet<>();
        if (ids == null) {
            return items;
        }
        for (String raw : ids) {
            if (raw == null) {
                continue;
            }
            Identifier id = Identifier.tryParse(raw.trim());
            if (id == null) {
                continue;
            }
            Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            if (item != null) {
                items.add(item);
            }
        }
        return items;
    }

    /** Returns the cached pool, rebuilding when the snapshot identity or id lists change. */
    public static List<Item> currentPool() {
        RandDropConfig.Data config = RandDropConfig.get();
        PoolCache cached = cache;
        if (cached.config() != config
                || cached.copperOnly() != config.dropCopperOnly
                || !Arrays.equals(cached.blacklist(), config.dropBlacklist)
                || !Arrays.equals(cached.whitelist(), config.dropWhitelist)) {
            String[] blacklist = config.dropBlacklist == null ? new String[0] : config.dropBlacklist.clone();
            String[] whitelist = config.dropWhitelist == null ? new String[0] : config.dropWhitelist.clone();
            cached = new PoolCache(config, blacklist, whitelist, config.dropCopperOnly, buildPool(config));
            cache = cached;
        }
        return cached.items();
    }

    public static List<ItemStack> createRandomStacks(ServerLevel level, int count) {
        List<Item> pool = currentPool();
        if (pool.isEmpty() || count <= 0) {
            return List.of();
        }
        RandomSource random = level.getRandom();
        List<ItemStack> stacks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Item item = pickItem(pool, random);
            if (item != null) {
                stacks.add(new ItemStack(item, 1));
            }
        }
        return stacks;
    }

    private static void spawnGeneratedItem(ServerLevel level, double x, double y, double z, ItemStack stack) {
        ItemEntity item = new ItemEntity(level, x, y, z, stack);
        item.setDefaultPickUpDelay();
        item.addTag(GENERATED_TAG);
        level.addFreshEntity(item);
    }

    public static void spawnRandomEntityDrops(ServerLevel level, Entity entity, int count) {
        for (ItemStack stack : createRandomStacks(level, count)) {
            spawnGeneratedItem(level, entity.getX(), entity.getY(), entity.getZ(), stack);
        }
    }

    /**
     * Remembers a vanilla drop of a non-living entity so a replace-style
     * removal can discard it. Recording only happens while such a removal
     * could still discard the drop.
     */
    public static void recordDrop(Entity source, ItemEntity item, ServerLevel level) {
        if (source == null || item == null || level == null || source instanceof LivingEntity) {
            return;
        }
        RandDropConfig.Data config = RandDropConfig.get();
        if (!config.dropEnabled
                || RandDropConfig.scope(config) == DropScope.MOBS
                || RandDropConfig.style(config) != DropStyle.REPLACE) {
            return;
        }
        EntityDropTracker.record(source, item, level.getGameTime());
    }

    public static boolean isDropSuppressed(Entity entity) {
        if (entity == null) {
            return false;
        }
        return entity.entityTags().contains(SUPPRESSED_TAG)
                || EntityDropTracker.isDeathSuppressed(entity);
    }

    public static LivingPlan planLivingDeath(LivingEntity entity, ServerLevel level) {
        if (level == null || level.isClientSide()) {
            return LivingPlan.NONE;
        }
        RandDropConfig.Data config = RandDropConfig.get();
        if (!config.dropEnabled) {
            return LivingPlan.NONE;
        }
        DropScope scope = RandDropConfig.scope(config);
        if (scope == DropScope.MOBS && !(entity instanceof Mob)) {
            return LivingPlan.NONE;
        }
        boolean rulesAllow;
        if (entity instanceof Player) {
            rulesAllow = !level.getGameRules().get(GameRules.KEEP_INVENTORY);
        } else if (entity instanceof Mob) {
            rulesAllow = level.getGameRules().get(GameRules.MOB_DROPS);
        } else {
            rulesAllow = level.getGameRules().get(GameRules.ENTITY_DROPS);
        }
        if (!rulesAllow) {
            return LivingPlan.NONE;
        }
        DropStyle style = RandDropConfig.style(config);
        if (style == DropStyle.REPLACE) {
            return new LivingPlan(true, true);
        }
        if (currentPool().isEmpty()) {
            return LivingPlan.NONE;
        }
        if (!rollDrop(config.dropChance, level.getRandom())) {
            return LivingPlan.NONE;
        }
        return new LivingPlan(false, true);
    }

    public static void onEntityRemove(Entity entity, Entity.RemovalReason reason) {
        if (entity == null) {
            return;
        }
        if (entity.getRemovalReason() != null || entity.entityTags().contains(GENERATED_TAG)) {
            EntityDropTracker.clearRecorded(entity);
            return;
        }
        Level rawLevel = entity.level();
        if (!(rawLevel instanceof ServerLevel level)) {
            EntityDropTracker.clearRecorded(entity);
            return;
        }
        RandDropConfig.Data config = RandDropConfig.get();
        boolean applies = config.dropEnabled
                && RandDropConfig.scope(config) != DropScope.MOBS
                && level.getGameRules().get(GameRules.ENTITY_DROPS)
                && isEligibleRemovalReason(entity, reason);
        if (!applies) {
            EntityDropTracker.clearRecorded(entity);
            return;
        }
        DropStyle style = RandDropConfig.style(config);
        if (style == DropStyle.REPLACE) {
            EntityDropTracker.discardRecorded(entity, level.getGameTime());
            entity.addTag(SUPPRESSED_TAG);
            spawnRandomEntityDrops(level, entity, config.dropCount);
        } else {
            EntityDropTracker.clearRecorded(entity);
            if (!currentPool().isEmpty() && rollDrop(config.dropChance, level.getRandom())) {
                spawnRandomEntityDrops(level, entity, config.dropCount);
            }
        }
    }

    private static boolean isEligibleRemovalReason(Entity entity, Entity.RemovalReason reason) {
        if (reason == null) {
            return false;
        }
        if (reason == Entity.RemovalReason.KILLED) {
            return true;
        }
        if (reason == Entity.RemovalReason.DISCARDED) {
            return !(entity instanceof ItemEntity
                    || entity instanceof ExperienceOrb
                    || entity instanceof Projectile);
        }
        return false;
    }

    private static boolean isBlockScopeActive(ServerLevel level, RandDropConfig.Data config) {
        return level != null
                && config.dropEnabled
                && RandDropConfig.scope(config) == DropScope.ENTITIES_AND_BLOCKS
                && level.getGameRules().get(GameRules.BLOCK_DROPS);
    }

    private static boolean hasNonEmpty(List<ItemStack> stacks) {
        if (stacks == null) {
            return false;
        }
        for (ItemStack stack : stacks) {
            if (stack != null && !stack.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public static List<ItemStack> modifyBlockDrops(ServerLevel level, List<ItemStack> vanilla) {
        if (level == null || vanilla == null) {
            return vanilla;
        }
        RandDropConfig.Data config = RandDropConfig.get();
        if (!isBlockScopeActive(level, config) || !hasNonEmpty(vanilla)) {
            return vanilla;
        }
        DropStyle style = RandDropConfig.style(config);
        if (style == DropStyle.REPLACE) {
            return new ArrayList<>(createRandomStacks(level, config.dropCount));
        }
        if (currentPool().isEmpty() || !rollDrop(config.dropChance, level.getRandom())) {
            return vanilla;
        }
        List<ItemStack> result = new ArrayList<>(vanilla);
        result.addAll(createRandomStacks(level, config.dropCount));
        return result;
    }

    public static void handleExplosionBlock(BlockState state, ServerLevel level, BlockPos pos, Explosion explosion,
            BiConsumer<ItemStack, BlockPos> consumer) {
        RandDropConfig.Data config = RandDropConfig.get();
        if (!isBlockScopeActive(level, config)) {
            state.onExplosionHit(level, pos, explosion, consumer);
            return;
        }
        DropStyle style = RandDropConfig.style(config);
        boolean[] sawNonEmpty = new boolean[1];
        BiConsumer<ItemStack, BlockPos> delegate = (stack, stackPos) -> {
            if (stack != null && !stack.isEmpty()) {
                sawNonEmpty[0] = true;
                if (style == DropStyle.REPLACE) {
                    return;
                }
            }
            consumer.accept(stack, stackPos);
        };
        state.onExplosionHit(level, pos, explosion, delegate);
        if (!sawNonEmpty[0]) {
            return;
        }
        if (style == DropStyle.REPLACE) {
            for (ItemStack stack : createRandomStacks(level, config.dropCount)) {
                consumer.accept(stack, pos);
            }
            return;
        }
        if (currentPool().isEmpty() || !rollDrop(config.dropChance, level.getRandom())) {
            return;
        }
        for (ItemStack stack : createRandomStacks(level, config.dropCount)) {
            consumer.accept(stack, pos);
        }
    }

    private record PoolCache(RandDropConfig.Data config, String[] blacklist, String[] whitelist,
            boolean copperOnly, List<Item> items) {
    }
}

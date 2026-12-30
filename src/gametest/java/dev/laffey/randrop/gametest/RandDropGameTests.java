package dev.laffey.randrop.gametest;

import dev.laffey.randrop.CopperItems;
import dev.laffey.randrop.DropScope;
import dev.laffey.randrop.DropStyle;
import dev.laffey.randrop.RandomDrop;
import dev.laffey.randrop.RandDropConfig;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.HashSet;
import java.util.List;

/**
 * Headless tests for RandDrop: pure config/pool/probability logic plus the
 * real mixin paths for living deaths, non-living entity removal, block drops,
 * explosions and game rules.
 */
public class RandDropGameTests {
    private static final BlockPos CENTER = new BlockPos(3, 3, 3);

    @GameTest(maxTicks = 20)
    public void config_defaults(GameTestHelper helper) {
        RandDropConfig.Data config = new RandDropConfig.Data();
        helper.assertTrue(config.dropEnabled, "dropEnabled 默认值应为 true");
        helper.assertFalse(config.dropCopperOnly, "dropCopperOnly 默认值应为 false");
        helper.assertTrue("mobs".equals(config.dropScope), "dropScope 默认值应为 mobs");
        helper.assertTrue("extra".equals(config.dropStyle), "dropStyle 默认值应为 extra");
        helper.assertTrue(config.dropChance == 0.5D, "dropChance 默认值应为 0.5");
        helper.assertTrue(config.dropCount == 1, "dropCount 默认值应为 1");
        helper.assertTrue(config.dropBlacklist != null && config.dropBlacklist.length == 0,
                "dropBlacklist 默认值应为空数组");
        helper.assertTrue(config.dropWhitelist != null && config.dropWhitelist.length == 0,
                "dropWhitelist 默认值应为空数组");
        helper.succeed();
    }

    @GameTest(maxTicks = 20)
    public void config_sanitize_falls_back_for_invalid_values_and_cleans_lists(GameTestHelper helper) {
        RandDropConfig.Data first = new RandDropConfig.Data();
        first.dropScope = "not_a_scope";
        first.dropStyle = "not_a_style";
        first.dropChance = Double.NaN;
        first.dropCount = 0;
        first.dropBlacklist = new String[]{
                " minecraft:bedrock ", "minecraft:bedrock", "bad id!", "minecraft:diamond", "", null};
        first.dropWhitelist = null;
        RandDropConfig.sanitize(first);
        helper.assertTrue("mobs".equals(first.dropScope), "非法 scope 应回退为 mobs");
        helper.assertTrue("extra".equals(first.dropStyle), "非法 style 应回退为 extra");
        helper.assertTrue(first.dropChance == 0.5D, "NaN 概率应回退为默认值 0.5");
        helper.assertTrue(first.dropCount == 1, "dropCount 为 0 应夹到 1");
        helper.assertValueEqual(first.dropBlacklist.length, 2, "列表应去重、修剪并忽略无法解析的条目");
        helper.assertTrue("minecraft:bedrock".equals(first.dropBlacklist[0])
                && "minecraft:diamond".equals(first.dropBlacklist[1]), "列表清理顺序与内容应正确");
        helper.assertTrue(first.dropWhitelist.length == 0, "null 列表应清洗为空数组");

        RandDropConfig.Data second = new RandDropConfig.Data();
        second.dropChance = -0.25D;
        second.dropCount = 100;
        second.dropScope = " ENTITIES_AND_BLOCKS ";
        second.dropStyle = " REPLACE ";
        RandDropConfig.sanitize(second);
        helper.assertTrue(second.dropChance == 0.0D, "负概率应夹到 0");
        helper.assertTrue(second.dropCount == 64, "dropCount 超上界应夹到 64");
        helper.assertTrue("entities_and_blocks".equals(second.dropScope), "合法枚举值应大小写不敏感地规范化");
        helper.assertTrue("replace".equals(second.dropStyle), "合法枚举值应大小写不敏感地规范化");

        RandDropConfig.Data third = new RandDropConfig.Data();
        third.dropChance = 2.5D;
        third.dropCount = -7;
        RandDropConfig.sanitize(third);
        helper.assertTrue(third.dropChance == 1.0D, "超过 1 的概率应夹到 1");
        helper.assertTrue(third.dropCount == 1, "负 dropCount 应夹到 1");

        RandDropConfig.Data fourth = new RandDropConfig.Data();
        fourth.dropChance = Double.POSITIVE_INFINITY;
        RandDropConfig.sanitize(fourth);
        helper.assertTrue(fourth.dropChance == 0.5D, "无穷大概率应回退默认值 0.5");

        RandDropConfig.Data raw = new RandDropConfig.Data();
        raw.dropScope = "unknown";
        raw.dropStyle = "unknown";
        helper.assertTrue(RandDropConfig.scope(raw) == DropScope.MOBS, "scope() 对未知值应回退 MOBS");
        helper.assertTrue(RandDropConfig.style(raw) == DropStyle.EXTRA, "style() 对未知值应回退 EXTRA");
        helper.succeed();
    }

    @GameTest(maxTicks = 20)
    public void drop_pool_excludes_air_blacklist_whitelist_and_unresolvable(GameTestHelper helper) {
        List<Item> defaultPool = RandomDrop.buildPool(new RandDropConfig.Data());
        helper.assertFalse(defaultPool.contains(Items.AIR), "物品池不应包含空气");
        helper.assertTrue(defaultPool.contains(Items.BEDROCK), "物品池应包含基岩");
        helper.assertTrue(defaultPool.contains(Items.DIRT), "物品池应包含泥土");
        int expected = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR) {
                expected++;
            }
        }
        helper.assertValueEqual(defaultPool.size(), expected, "默认物品池应包含全部非空气物品");

        RandDropConfig.Data blacklisted = new RandDropConfig.Data();
        blacklisted.dropBlacklist = new String[]{
                "minecraft:bedrock", "minecraft:diamond", "minecraft:not_a_real_item", "not a valid id!"};
        List<Item> blacklistPool = RandomDrop.buildPool(blacklisted);
        helper.assertFalse(blacklistPool.contains(Items.BEDROCK), "黑名单物品不应出现在池中");
        helper.assertFalse(blacklistPool.contains(Items.DIAMOND), "黑名单物品不应出现在池中");
        helper.assertTrue(blacklistPool.contains(Items.DIRT), "非黑名单物品应保留");
        helper.assertFalse(blacklistPool.contains(Items.AIR), "池中始终不应包含空气");
        helper.assertValueEqual(blacklistPool.size(), expected - 2, "无法解析的黑名单条目不应对池产生影响");

        RandDropConfig.Data whitelisted = new RandDropConfig.Data();
        whitelisted.dropWhitelist = new String[]{
                "minecraft:bedrock", "minecraft:diamond", "minecraft:not_a_real_item"};
        List<Item> whitelistPool = RandomDrop.buildPool(whitelisted);
        helper.assertValueEqual(whitelistPool.size(), 2, "白名单非空时只保留可解析的白名单物品");
        helper.assertTrue(whitelistPool.contains(Items.BEDROCK) && whitelistPool.contains(Items.DIAMOND),
                "白名单物品应在池中");

        RandDropConfig.Data both = new RandDropConfig.Data();
        both.dropWhitelist = new String[]{"minecraft:bedrock", "minecraft:diamond"};
        both.dropBlacklist = new String[]{"minecraft:diamond"};
        List<Item> bothPool = RandomDrop.buildPool(both);
        helper.assertValueEqual(bothPool.size(), 1, "白名单应再被黑名单过滤");
        helper.assertTrue(bothPool.contains(Items.BEDROCK), "白名单中未被拉黑的物品应保留");

        RandDropConfig.Data invalidWhitelist = new RandDropConfig.Data();
        invalidWhitelist.dropWhitelist = new String[]{"minecraft:not_a_real_item"};
        helper.assertTrue(RandomDrop.buildPool(invalidWhitelist).isEmpty(),
                "白名单非空但全部无法解析时应得到空物品池");
        RandDropConfig.Data airWhitelist = new RandDropConfig.Data();
        airWhitelist.dropWhitelist = new String[]{"minecraft:air"};
        helper.assertTrue(RandomDrop.buildPool(airWhitelist).isEmpty(), "白名单只含空气时物品池应为空");
        helper.assertTrue(RandomDrop.pickItem(List.of(), RandomSource.create(1L)) == null,
                "空物品池抽取应返回 null");
        helper.assertTrue(RandomDrop.pickItem(List.of(Items.BEDROCK), RandomSource.create(1L)) == Items.BEDROCK,
                "单元素物品池应抽出该元素");
        helper.succeed();
    }

    @GameTest(maxTicks = 20)
    public void copper_only_pool_contains_only_listed_copper_items(GameTestHelper helper) {
        RandDropConfig.Data config = new RandDropConfig.Data();
        config.dropCopperOnly = true;
        List<Item> pool = RandomDrop.buildPool(config);
        helper.assertValueEqual(CopperItems.ids().length, 140, "铜物品清单应有 140 个条目");
        helper.assertValueEqual(pool.size(), 140, "开启 dropCopperOnly 时物品池应恰好包含 140 个铜物品");
        helper.assertValueEqual(new HashSet<>(pool).size(), pool.size(), "铜物品池不应包含重复物品");
        helper.assertTrue(pool.contains(Items.COPPER_INGOT), "物品池应包含铜锭");
        helper.assertTrue(pool.contains(Items.COPPER_BLOCK.weathering().unaffected()), "物品池应包含铜块");
        helper.assertTrue(pool.contains(Items.COPPER_BLOCK.waxed().oxidized()), "物品池应包含涂蜡的氧化铜块");
        helper.assertTrue(pool.contains(Items.LIGHTNING_ROD.weathering().unaffected()), "物品池应包含避雷针");
        helper.assertTrue(pool.contains(Items.LIGHTNING_ROD.waxed().weathered()), "物品池应包含涂蜡的锈蚀避雷针");
        helper.assertFalse(pool.contains(Items.AIR), "物品池不应包含空气");
        helper.assertFalse(pool.contains(Items.BEDROCK), "物品池不应包含基岩");
        helper.assertFalse(pool.contains(Items.DIRT), "物品池不应包含泥土");
        helper.assertFalse(pool.contains(Items.BRUSH), "物品池不应包含刷子");
        helper.assertFalse(pool.contains(Items.SPYGLASS), "物品池不应包含望远镜");
        for (Item item : pool) {
            String id = BuiltInRegistries.ITEM.getKey(item).toString();
            helper.assertTrue(id.startsWith("minecraft:"), "铜物品池只应包含原版物品，实际包含 " + id);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 20)
    public void copper_only_pool_ignores_whitelist_and_blacklist(GameTestHelper helper) {
        RandDropConfig.Data config = new RandDropConfig.Data();
        config.dropCopperOnly = true;
        config.dropWhitelist = new String[]{"minecraft:bedrock"};
        config.dropBlacklist = new String[]{"minecraft:copper_ingot"};
        List<Item> pool = RandomDrop.buildPool(config);
        helper.assertValueEqual(pool.size(), 140, "开启 dropCopperOnly 时白名单和黑名单不应影响物品池");
        helper.assertTrue(pool.contains(Items.COPPER_INGOT), "黑名单中的铜锭仍应留在铜物品池中");
        helper.assertFalse(pool.contains(Items.BEDROCK), "白名单中的基岩不应进入铜物品池");
        helper.succeed();
    }

    @GameTest(maxTicks = 20)
    public void copper_only_disabled_keeps_default_pool(GameTestHelper helper) {
        RandDropConfig.Data config = new RandDropConfig.Data();
        config.dropCopperOnly = false;
        List<Item> pool = RandomDrop.buildPool(config);
        List<Item> defaultPool = RandomDrop.buildPool(new RandDropConfig.Data());
        helper.assertValueEqual(pool.size(), defaultPool.size(), "关闭 dropCopperOnly 时物品池应与默认物品池大小一致");
        helper.assertTrue(pool.containsAll(defaultPool) && defaultPool.containsAll(pool),
                "关闭 dropCopperOnly 时物品池应与默认物品池一致");
        helper.assertTrue(pool.contains(Items.BEDROCK) && pool.contains(Items.DIRT)
                && pool.contains(Items.COPPER_INGOT), "关闭 dropCopperOnly 时物品池应包含非铜物品和铜物品");
        helper.assertFalse(pool.contains(Items.AIR), "关闭 dropCopperOnly 时物品池仍不应包含空气");
        helper.succeed();
    }

    @GameTest(maxTicks = 20)
    public void copper_only_toggle_takes_effect_immediately(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            RandDropConfig.update(config -> {
                config.dropEnabled = true;
                config.dropCopperOnly = false;
                config.dropBlacklist = new String[0];
                config.dropWhitelist = new String[0];
            });
            helper.assertTrue(RandomDrop.currentPool().contains(Items.BEDROCK),
                    "关闭 dropCopperOnly 时缓存物品池应包含非铜物品");
            RandDropConfig.update(config -> config.dropCopperOnly = true);
            List<Item> copperPool = RandomDrop.currentPool();
            helper.assertValueEqual(copperPool.size(), 140, "切换到 dropCopperOnly 后缓存物品池应立即变为铜物品池");
            helper.assertTrue(copperPool.contains(Items.COPPER_INGOT) && !copperPool.contains(Items.BEDROCK),
                    "切换后的缓存物品池应只包含铜物品");
            RandDropConfig.update(config -> config.dropCopperOnly = false);
            helper.assertTrue(RandomDrop.currentPool().contains(Items.BEDROCK),
                    "再次关闭 dropCopperOnly 后缓存物品池应恢复默认物品池");
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 20)
    public void drop_chance_boundaries_and_fixed_seed_sampling(GameTestHelper helper) {
        helper.assertFalse(RandomDrop.rollDrop(0.0D, RandomSource.create(1L)), "概率为 0 时不应掉落");
        helper.assertTrue(RandomDrop.rollDrop(1.0D, RandomSource.create(1L)), "概率为 1 时应总是掉落");
        helper.assertFalse(RandomDrop.rollDrop(Double.NaN, RandomSource.create(1L)), "NaN 概率不应掉落");
        helper.assertFalse(RandomDrop.rollDrop(-0.5D, RandomSource.create(1L)), "负概率不应掉落");

        int trials = 10000;
        RandomSource firstRandom = RandomSource.create(42L);
        RandomSource secondRandom = RandomSource.create(42L);
        int firstHits = 0;
        int secondHits = 0;
        for (int i = 0; i < trials; i++) {
            boolean firstHit = RandomDrop.rollDrop(0.5D, firstRandom);
            boolean secondHit = RandomDrop.rollDrop(0.5D, secondRandom);
            helper.assertTrue(firstHit == secondHit, "固定种子应产生完全相同的抽样序列");
            if (firstHit) {
                firstHits++;
            }
            if (secondHit) {
                secondHits++;
            }
        }
        helper.assertValueEqual(secondHits, firstHits, "相同种子的命中次数应一致");
        double rate = (double) firstHits / trials;
        helper.assertTrue(Math.abs(rate - 0.5D) < 0.02D, "固定种子命中率应接近 0.5，实际 " + rate);

        List<Item> twoItems = List.of(Items.BEDROCK, Items.DIAMOND);
        RandomSource pickRandom = RandomSource.create(7L);
        int bedrockPicks = 0;
        for (int i = 0; i < 2000; i++) {
            Item picked = RandomDrop.pickItem(twoItems, pickRandom);
            if (picked == Items.BEDROCK) {
                bedrockPicks++;
            } else {
                helper.assertTrue(picked == Items.DIAMOND, "抽样结果应只来自物品池");
            }
        }
        double pickRate = (double) bedrockPicks / 2000;
        helper.assertTrue(Math.abs(pickRate - 0.5D) < 0.05D, "两元素物品池抽样应大致均匀，实际 " + pickRate);
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void mob_death_extra_keeps_vanilla_and_adds_random(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "mobs", "extra", 1.0D, 1, "minecraft:bedrock");
            Mob chicken = spawnNoGravityChicken(helper, CENTER);
            helper.kill(chicken);
            helper.assertItemEntityPresent(Items.BEDROCK, CENTER, 2.5D);
            helper.assertItemEntityPresent(Items.CHICKEN, CENTER, 2.5D);
            helper.assertValueEqual(countItemEntities(helper, Items.BEDROCK, CENTER, 2.5D), 1,
                    "生物死亡应只触发一次随机掉落");
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void mob_death_extra_zero_chance_adds_nothing(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "mobs", "extra", 0.0D, 1, "minecraft:bedrock");
            Mob chicken = spawnNoGravityChicken(helper, CENTER);
            helper.kill(chicken);
            helper.assertItemEntityNotPresent(Items.BEDROCK, CENTER, 2.5D);
            helper.assertItemEntityPresent(Items.CHICKEN, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void mob_death_replace_removes_vanilla_and_drops_random(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "mobs", "replace", 1.0D, 1, "minecraft:bedrock");
            Mob chicken = spawnNoGravityChicken(helper, CENTER);
            helper.kill(chicken);
            helper.assertItemEntityPresent(Items.BEDROCK, CENTER, 2.5D);
            helper.assertItemEntityNotPresent(Items.CHICKEN, CENTER, 2.5D);
            helper.assertItemEntityNotPresent(Items.FEATHER, CENTER, 2.5D);
            helper.assertValueEqual(countItemEntities(helper, Items.BEDROCK, CENTER, 2.5D), 1,
                    "replace 下生物死亡应只生成一组随机掉落");
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void mob_death_replace_keeps_experience(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "mobs", "replace", 1.0D, 1, "minecraft:bedrock");
            ServerLevel level = helper.getLevel();
            Mob chicken = spawnNoGravityChicken(helper, CENTER);
            Player attacker = helper.makeMockPlayer(GameType.SURVIVAL);
            helper.hurt(chicken, level.damageSources().playerAttack(attacker), 100.0F);
            helper.assertTrue(chicken.isDeadOrDying(), "鸡应被击杀");
            helper.assertItemEntityPresent(Items.BEDROCK, CENTER, 2.5D);
            helper.assertItemEntityNotPresent(Items.CHICKEN, CENTER, 2.5D);
            helper.assertFalse(helper.getEntities(EntityTypes.EXPERIENCE_ORB, CENTER, 3.0D).isEmpty(),
                    "replace 不应影响经验掉落");
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void mob_death_disabled_does_nothing(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(false, "mobs", "replace", 1.0D, 1, "minecraft:bedrock");
            Mob chicken = spawnNoGravityChicken(helper, CENTER);
            helper.kill(chicken);
            helper.assertItemEntityNotPresent(Items.BEDROCK, CENTER, 2.5D);
            helper.assertItemEntityPresent(Items.CHICKEN, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void drop_count_three_spawns_three_single_item_entities(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "mobs", "extra", 1.0D, 3, "minecraft:bedrock");
            Mob chicken = spawnNoGravityChicken(helper, CENTER);
            helper.kill(chicken);
            List<ItemEntity> items = helper.getEntities(EntityTypes.ITEM, CENTER, 2.5D);
            int bedrockEntities = 0;
            for (ItemEntity itemEntity : items) {
                ItemStack stack = itemEntity.getItem();
                if (stack.is(Items.BEDROCK)) {
                    bedrockEntities++;
                    helper.assertValueEqual(stack.getCount(), 1, "每个掉落物实体应只包含 1 个物品");
                }
            }
            helper.assertValueEqual(bedrockEntities, 3, "dropCount=3 时应生成 3 个随机物品实体");
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void copper_only_mob_death_extra_drops_only_copper_and_keeps_vanilla(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            RandDropConfig.update(config -> {
                config.dropEnabled = true;
                config.dropCopperOnly = true;
                config.dropScope = "mobs";
                config.dropStyle = "extra";
                config.dropChance = 1.0D;
                config.dropCount = 3;
                config.dropBlacklist = new String[]{"minecraft:copper_ingot"};
                config.dropWhitelist = new String[]{"minecraft:bedrock"};
            });
            List<Item> copperPool = CopperItems.items();
            Mob chicken = spawnNoGravityChicken(helper, CENTER);
            helper.kill(chicken);
            helper.assertItemEntityPresent(Items.CHICKEN, CENTER, 2.5D);
            int generated = 0;
            for (ItemEntity itemEntity : helper.getEntities(EntityTypes.ITEM, CENTER, 2.5D)) {
                ItemStack stack = itemEntity.getItem();
                if (itemEntity.entityTags().contains(RandomDrop.GENERATED_TAG)) {
                    generated++;
                    helper.assertTrue(copperPool.contains(stack.getItem()),
                            "随机掉落应只包含铜物品，实际为 " + BuiltInRegistries.ITEM.getKey(stack.getItem()));
                    helper.assertValueEqual(stack.getCount(), 1, "每个随机掉落物实体应只包含 1 个物品");
                } else {
                    helper.assertTrue(stack.is(Items.CHICKEN) || stack.is(Items.FEATHER),
                            "非随机掉落实体应仍是原版掉落，实际为 " + BuiltInRegistries.ITEM.getKey(stack.getItem()));
                }
            }
            helper.assertValueEqual(generated, 3, "概率为 1 且 dropCount=3 时应生成 3 个随机物品实体");
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void scope_mobs_armor_stand_does_not_trigger(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "mobs", "extra", 1.0D, 1, "minecraft:bedrock");
            ArmorStand stand = breakArmorStand(helper, CENTER);
            helper.assertTrue(stand.isRemoved(), "盔甲架应被击毁");
            helper.assertItemEntityNotPresent(Items.BEDROCK, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void scope_mobs_player_does_not_trigger(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "mobs", "extra", 1.0D, 1, "minecraft:bedrock");
            Player player = killMockPlayer(helper, CENTER);
            helper.assertTrue(player.isDeadOrDying(), "模拟玩家应死亡");
            helper.assertItemEntityNotPresent(Items.BEDROCK, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void scope_entities_armor_stand_triggers_once(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities", "extra", 1.0D, 1, "minecraft:bedrock");
            ArmorStand stand = breakArmorStand(helper, CENTER);
            helper.assertTrue(stand.isRemoved(), "盔甲架应被击毁");
            helper.assertValueEqual(countItemEntities(helper, Items.BEDROCK, CENTER, 2.5D), 1,
                    "entities 范围下盔甲架应触发且只触发一次");
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void scope_entities_player_triggers_once(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities", "extra", 1.0D, 1, "minecraft:bedrock");
            Player player = killMockPlayer(helper, CENTER);
            helper.assertTrue(player.isDeadOrDying(), "模拟玩家应死亡");
            helper.assertValueEqual(countItemEntities(helper, Items.BEDROCK, CENTER, 2.5D), 1,
                    "entities 范围下玩家应触发且只触发一次");
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void scope_entities_does_not_affect_blocks(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities", "replace", 1.0D, 1, "minecraft:diamond");
            destroyBlock(helper, CENTER, Blocks.DIRT);
            helper.assertItemEntityNotPresent(Items.DIAMOND, CENTER, 2.5D);
            helper.assertItemEntityPresent(Items.DIRT, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void item_frame_break_extra_triggers_and_keeps_frame_item(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities", "extra", 1.0D, 1, "minecraft:bedrock");
            ItemFrame frame = spawnItemFrame(helper, CENTER);
            helper.hurt(frame, helper.getLevel().damageSources().generic(), 1.0F);
            helper.assertTrue(frame.isRemoved(), "物品展示框应被击毁");
            helper.assertValueEqual(countItemEntities(helper, Items.BEDROCK, CENTER, 2.5D), 1,
                    "物品展示框被击毁应触发随机掉落");
            helper.assertItemEntityPresent(Items.ITEM_FRAME, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void item_frame_break_replace_suppresses_frame_item(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities", "replace", 1.0D, 1, "minecraft:bedrock");
            ItemFrame frame = spawnItemFrame(helper, CENTER);
            helper.hurt(frame, helper.getLevel().damageSources().generic(), 1.0F);
            helper.assertTrue(frame.isRemoved(), "物品展示框应被击毁");
            helper.assertItemEntityPresent(Items.BEDROCK, CENTER, 2.5D);
            helper.assertItemEntityNotPresent(Items.ITEM_FRAME, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void discarded_item_entity_does_not_trigger(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities", "replace", 1.0D, 1, "minecraft:bedrock");
            ItemEntity itemEntity = helper.spawnItem(Items.DIRT, CENTER);
            helper.discard(itemEntity);
            helper.assertTrue(itemEntity.isRemoved(), "掉落实体应被丢弃");
            helper.assertItemEntityNotPresent(Items.BEDROCK, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void discarded_experience_orb_does_not_trigger(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities", "replace", 1.0D, 1, "minecraft:bedrock");
            Entity orb = helper.spawn(EntityTypes.EXPERIENCE_ORB, CENTER);
            helper.discard(orb);
            helper.assertTrue(orb.isRemoved(), "经验球应被丢弃");
            helper.assertItemEntityNotPresent(Items.BEDROCK, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void discarded_projectile_does_not_trigger(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities", "replace", 1.0D, 1, "minecraft:bedrock");
            Entity arrow = helper.spawn(EntityTypes.ARROW, CENTER);
            helper.discard(arrow);
            helper.assertTrue(arrow.isRemoved(), "投射物应被丢弃");
            helper.assertItemEntityNotPresent(Items.BEDROCK, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void generated_item_entity_never_triggers(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities", "replace", 1.0D, 1, "minecraft:bedrock");
            ItemEntity discardedGenerated = helper.spawnItem(Items.DIRT, CENTER);
            discardedGenerated.addTag(RandomDrop.GENERATED_TAG);
            helper.discard(discardedGenerated);
            helper.assertItemEntityNotPresent(Items.BEDROCK, CENTER, 2.5D);

            ItemEntity killedGenerated = helper.spawnItem(Items.COBBLESTONE, CENTER);
            killedGenerated.addTag(RandomDrop.GENERATED_TAG);
            helper.kill(killedGenerated);
            helper.assertItemEntityNotPresent(Items.BEDROCK, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void killed_non_living_entity_trigger_is_allowed(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities", "extra", 1.0D, 1, "minecraft:bedrock");
            ItemEntity itemEntity = helper.spawnItem(Items.DIRT, CENTER);
            helper.kill(itemEntity);
            helper.assertTrue(itemEntity.isRemoved(), "掉落实体应被移除");
            helper.assertValueEqual(countItemEntities(helper, Items.BEDROCK, CENTER, 2.5D), 1,
                    "非生物实体 KILLED 应触发随机掉落");
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void block_break_extra_adds_random_to_vanilla(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities_and_blocks", "extra", 1.0D, 1, "minecraft:diamond");
            destroyBlock(helper, CENTER, Blocks.DIRT);
            helper.assertItemEntityPresent(Items.DIRT, CENTER, 2.5D);
            helper.assertValueEqual(countItemEntities(helper, Items.DIAMOND, CENTER, 2.5D), 1,
                    "extra 方式破坏方块应在原版掉落之外追加随机物品");
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void block_break_replace_only_drops_random(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities_and_blocks", "replace", 1.0D, 1, "minecraft:diamond");
            destroyBlock(helper, CENTER, Blocks.DIRT);
            helper.assertItemEntityPresent(Items.DIAMOND, CENTER, 2.5D);
            helper.assertItemEntityNotPresent(Items.DIRT, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void block_break_without_vanilla_drops_does_not_trigger(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities_and_blocks", "replace", 1.0D, 1, "minecraft:diamond");
            destroyBlock(helper, CENTER, Blocks.GLASS);
            helper.assertBlockNotPresent(Blocks.GLASS, CENTER);
            helper.assertItemEntityNotPresent(Items.DIAMOND, CENTER, 2.5D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 60)
    public void explosion_block_extra_adds_random(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities_and_blocks", "extra", 1.0D, 1, "minecraft:diamond");
            BlockPos pos = new BlockPos(3, 4, 3);
            helper.setBlock(pos, Blocks.DIRT);
            explodeAt(helper, pos, 1.0F);
            helper.assertBlockNotPresent(Blocks.DIRT, pos);
            helper.assertItemEntityPresent(Items.DIRT, pos, 3.0D);
            helper.assertItemEntityPresent(Items.DIAMOND, pos, 3.0D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 60)
    public void explosion_block_replace_only_drops_random(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        try {
            applyConfig(true, "entities_and_blocks", "replace", 1.0D, 1, "minecraft:diamond");
            BlockPos pos = new BlockPos(3, 4, 3);
            helper.setBlock(pos, Blocks.DIRT);
            explodeAt(helper, pos, 1.0F);
            helper.assertBlockNotPresent(Blocks.DIRT, pos);
            helper.assertItemEntityPresent(Items.DIAMOND, pos, 3.0D);
            helper.assertItemEntityNotPresent(Items.DIRT, pos, 3.0D);
        } finally {
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void gamerule_mob_drops_false_blocks_mob_trigger(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        ServerLevel level = helper.getLevel();
        boolean previousRule = level.getGameRules().get(GameRules.MOB_DROPS);
        try {
            level.getGameRules().set(GameRules.MOB_DROPS, false, level.getServer());
            applyConfig(true, "mobs", "extra", 1.0D, 1, "minecraft:diamond");
            Mob chicken = spawnNoGravityChicken(helper, CENTER);
            helper.kill(chicken);
            helper.assertItemEntityNotPresent(Items.DIAMOND, CENTER, 2.5D);
        } finally {
            level.getGameRules().set(GameRules.MOB_DROPS, previousRule, level.getServer());
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void gamerule_block_drops_false_blocks_block_trigger(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        ServerLevel level = helper.getLevel();
        boolean previousRule = level.getGameRules().get(GameRules.BLOCK_DROPS);
        try {
            level.getGameRules().set(GameRules.BLOCK_DROPS, false, level.getServer());
            applyConfig(true, "entities_and_blocks", "extra", 1.0D, 1, "minecraft:diamond");
            destroyBlock(helper, CENTER, Blocks.DIRT);
            helper.assertItemEntityNotPresent(Items.DIAMOND, CENTER, 2.5D);
        } finally {
            level.getGameRules().set(GameRules.BLOCK_DROPS, previousRule, level.getServer());
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void gamerule_keep_inventory_true_blocks_player_trigger(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        ServerLevel level = helper.getLevel();
        boolean previousRule = level.getGameRules().get(GameRules.KEEP_INVENTORY);
        try {
            level.getGameRules().set(GameRules.KEEP_INVENTORY, true, level.getServer());
            applyConfig(true, "entities", "extra", 1.0D, 1, "minecraft:diamond");
            Player player = killMockPlayer(helper, CENTER);
            helper.assertTrue(player.isDeadOrDying(), "模拟玩家应死亡");
            helper.assertItemEntityNotPresent(Items.DIAMOND, CENTER, 2.5D);
        } finally {
            level.getGameRules().set(GameRules.KEEP_INVENTORY, previousRule, level.getServer());
            restoreConfig(previous);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void gamerule_entity_drops_false_blocks_other_entity_trigger(GameTestHelper helper) {
        RandDropConfig.Data previous = RandDropConfig.get();
        ServerLevel level = helper.getLevel();
        boolean previousRule = level.getGameRules().get(GameRules.ENTITY_DROPS);
        try {
            level.getGameRules().set(GameRules.ENTITY_DROPS, false, level.getServer());
            applyConfig(true, "entities", "extra", 1.0D, 1, "minecraft:diamond");
            ItemFrame frame = spawnItemFrame(helper, CENTER);
            helper.hurt(frame, level.damageSources().generic(), 1.0F);
            helper.assertItemEntityNotPresent(Items.DIAMOND, CENTER, 2.5D);
        } finally {
            level.getGameRules().set(GameRules.ENTITY_DROPS, previousRule, level.getServer());
            restoreConfig(previous);
        }
        helper.succeed();
    }

    private static Mob spawnNoGravityChicken(GameTestHelper helper, BlockPos pos) {
        Mob chicken = helper.spawnWithNoFreeWill(EntityTypes.CHICKEN, pos);
        chicken.setNoGravity(true);
        return chicken;
    }

    private static ArmorStand breakArmorStand(GameTestHelper helper, BlockPos pos) {
        ArmorStand stand = helper.spawn(EntityTypes.ARMOR_STAND, pos);
        stand.setNoGravity(true);
        ServerLevel level = helper.getLevel();
        helper.hurt(stand, level.damageSources().explosion(null, null), 1.0F);
        return stand;
    }

    private static Player killMockPlayer(GameTestHelper helper, BlockPos pos) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos abs = helper.absolutePos(pos);
        player.setPos(abs.getX() + 0.5D, abs.getY(), abs.getZ() + 0.5D);
        player.getAbilities().mayBuild = true;
        player.hurtServer(level, level.damageSources().generic(), 10000.0F);
        return player;
    }

    private static ItemFrame spawnItemFrame(GameTestHelper helper, BlockPos pos) {
        ServerLevel level = helper.getLevel();
        helper.setBlock(pos.north(), Blocks.STONE);
        helper.setBlock(pos.south(), Blocks.STONE);
        ItemFrame frame = new ItemFrame(level, helper.absolutePos(pos), Direction.NORTH);
        level.addFreshEntity(frame);
        return frame;
    }

    private static void destroyBlock(GameTestHelper helper, BlockPos pos, Block block) {
        helper.setBlock(pos, block);
        ServerLevel level = helper.getLevel();
        boolean destroyed = level.destroyBlock(helper.absolutePos(pos), true);
        helper.assertTrue(destroyed, "测试方块应被成功破坏");
    }

    private static void explodeAt(GameTestHelper helper, BlockPos pos, float power) {
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(pos);
        level.explode(null, abs.getX() + 0.5D, abs.getY() + 0.5D, abs.getZ() + 0.5D, power,
                Level.ExplosionInteraction.BLOCK);
    }

    private static int countItemEntities(GameTestHelper helper, Item item, BlockPos pos, double radius) {
        int count = 0;
        for (ItemEntity itemEntity : helper.getEntities(EntityTypes.ITEM, pos, radius)) {
            if (itemEntity.getItem().is(item)) {
                count++;
            }
        }
        return count;
    }

    private static void applyConfig(boolean enabled, String scope, String style, double chance, int count,
            String whitelistItem) {
        RandDropConfig.update(config -> {
            config.dropEnabled = enabled;
            config.dropCopperOnly = false;
            config.dropScope = scope;
            config.dropStyle = style;
            config.dropChance = chance;
            config.dropCount = count;
            config.dropBlacklist = new String[0];
            config.dropWhitelist = whitelistItem == null ? new String[0] : new String[]{whitelistItem};
        });
    }

    private static void restoreConfig(RandDropConfig.Data previous) {
        RandDropConfig.update(config -> {
            config.dropEnabled = previous.dropEnabled;
            config.dropCopperOnly = previous.dropCopperOnly;
            config.dropScope = previous.dropScope;
            config.dropStyle = previous.dropStyle;
            config.dropChance = previous.dropChance;
            config.dropCount = previous.dropCount;
            config.dropBlacklist = previous.dropBlacklist.clone();
            config.dropWhitelist = previous.dropWhitelist.clone();
        });
    }
}

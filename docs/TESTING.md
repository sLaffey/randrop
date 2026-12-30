# RandDrop 测试说明

本文面向测试与维护人员，说明如何构建项目、运行自动测试以及在游戏内手动验证。所有命令都在项目根目录执行。

## 环境要求

- Java 25 及以上版本。
- 项目自带 Gradle 包装脚本，不需要另外安装 Gradle。
- 如果系统默认的 Java 版本低于 25，请先把环境变量 `JAVA_HOME` 指向 JDK 25 的安装目录。
- 构建和测试需要联网下载依赖。
- 不要同时运行多个 Gradle 任务或多个服务端实例。

## 构建

```bash
./gradlew build --console=plain
```

该命令完成编译、打包并执行自动测试，构建产物位于 `build/libs/randrop-1.0.0.jar`。

## 自动测试

```bash
./gradlew runGameTest --console=plain
```

- 测试代码位于 `src/gametest/java/dev/laffey/randrop/gametest/RandDropGameTests.java`，共 36 个用例。运行器会报告 37 个测试通过，多出的 1 个是游戏内置的固定用例。
- 测试在无头的服务端环境中运行，测试世界保持原版地形。
- 修改配置或游戏规则的用例在结束时恢复原值。

| 分组 | 用例 | 验证内容 |
| --- | --- | --- |
| 配置 | `config_defaults` | 全部配置项的默认值 |
| 配置 | `config_sanitize_falls_back_for_invalid_values_and_cleans_lists` | 非法取值回退、越界限制、名单清洗 |
| 铜物品开关 | `copper_only_pool_contains_only_listed_copper_items` | 打开后只从清单里的 140 种原版铜物品中抽取，不含空气和其他物品 |
| 铜物品开关 | `copper_only_pool_ignores_whitelist_and_blacklist` | 打开后白名单和黑名单不生效 |
| 铜物品开关 | `copper_only_disabled_keeps_default_pool` | 关闭时与默认行为一致 |
| 铜物品开关 | `copper_only_toggle_takes_effect_immediately` | 切换开关后立即生效 |
| 铜物品开关 | `copper_only_mob_death_extra_drops_only_copper_and_keeps_vanilla` | 生物死亡时随机掉落只有铜物品，原版掉落物保留 |
| 物品范围 | `drop_pool_excludes_air_blacklist_whitelist_and_unresolvable` | 排除空气、黑名单、白名单、无法识别的条目、空范围 |
| 概率 | `drop_chance_boundaries_and_fixed_seed_sampling` | 概率边界与固定种子抽样 |
| 生物死亡 | `mob_death_extra_keeps_vanilla_and_adds_random`、`mob_death_extra_zero_chance_adds_nothing` | 额外方式下保留原版掉落物，并按概率追加随机物品 |
| 生物死亡 | `mob_death_replace_removes_vanilla_and_drops_random`、`mob_death_replace_keeps_experience` | 替换方式下取消原版掉落物，经验照常掉落 |
| 生物死亡 | `mob_death_disabled_does_nothing` | 关闭开关时不触发 |
| 数量 | `drop_count_three_spawns_three_single_item_entities` | 数量为 3 时生成 3 个掉落物，每个含 1 个物品 |
| 范围 | `scope_mobs_armor_stand_does_not_trigger`、`scope_mobs_player_does_not_trigger` | 只掉落生物时，盔甲架和玩家不触发 |
| 范围 | `scope_entities_armor_stand_triggers_once`、`scope_entities_player_triggers_once` | 所有实体范围下，盔甲架和玩家各触发一次 |
| 范围 | `scope_entities_does_not_affect_blocks` | 所有实体范围下，方块不触发 |
| 其他实体 | `item_frame_break_extra_triggers_and_keeps_frame_item`、`item_frame_break_replace_suppresses_frame_item` | 物品展示框被击毁时的两种方式 |
| 其他实体 | `discarded_item_entity_does_not_trigger`、`discarded_experience_orb_does_not_trigger`、`discarded_projectile_does_not_trigger` | 掉落物、经验球、投射物被丢弃时不触发 |
| 其他实体 | `generated_item_entity_never_triggers` | 模组生成的掉落物不会再次触发 |
| 其他实体 | `killed_non_living_entity_trigger_is_allowed` | 非生物实体被杀死时触发 |
| 方块 | `block_break_extra_adds_random_to_vanilla`、`block_break_replace_only_drops_random` | 破坏方块时的两种方式 |
| 方块 | `block_break_without_vanilla_drops_does_not_trigger` | 原版不掉落物品的方块不触发 |
| 爆炸 | `explosion_block_extra_adds_random`、`explosion_block_replace_only_drops_random` | 爆炸摧毁方块时的两种方式 |
| 游戏规则 | `gamerule_mob_drops_false_blocks_mob_trigger`、`gamerule_block_drops_false_blocks_block_trigger`、`gamerule_keep_inventory_true_blocks_player_trigger`、`gamerule_entity_drops_false_blocks_other_entity_trigger` | 关闭对应规则时不触发 |

## 手动验证

在单人游戏或专用服务器中安装模组后，按下面的步骤核对功能。为了便于观察，先执行：

```text
/randrop set dropChance 1
/randrop set dropWhitelist minecraft:bedrock
```

1. 执行 `/randrop status`，确认显示的是当前配置。
2. 击杀任意生物，确认原版掉落物之外多出 1 个基岩。
3. 执行 `/randrop set dropChance 0` 后再次击杀，确认不再出现基岩。
4. 执行 `/randrop set dropStyle replace` 后击杀生物，确认只有基岩，没有原版掉落物。
5. 执行 `/randrop set dropScope entities` 后击毁一个物品展示框，确认出现基岩。
6. 执行 `/randrop set dropScope entities_and_blocks` 后挖掉一块泥土，确认出现基岩。
7. 执行 `/randrop set dropCount 3` 后击杀生物，确认出现 3 个基岩。
8. 把游戏规则 `mob_drops` 设为 `false` 后击杀生物，确认不出现基岩。
9. 执行 `/randrop set dropEnabled false`，确认任何来源都不再掉落。
10. 执行 `/randrop reload`，确认提示重新加载成功。

接着验证只掉落铜物品：

11. 执行 `/randrop set dropChance 1`、`/randrop set dropStyle extra`、`/randrop set dropScope mobs`。
12. 执行 `/randrop set dropCopperOnly true` 后击杀生物，确认随机掉落只有铜物品，原版掉落物仍然存在。
13. 保持开关打开，执行 `/randrop set dropCount 5` 后击杀生物，确认出现的 5 个随机物品全部是铜物品。
14. 保持开关打开，再次确认不会出现基岩，白名单此时不生效。
15. 执行 `/randrop set dropCopperOnly false` 后击杀生物，确认随机掉落恢复为原来的范围。

验证结束后请把配置改回默认值。名单只能通过编辑 `config/randrop.json` 清空，把数组改成 `[]` 后再执行 `/randrop reload`。

## 常见问题

- **构建提示 Java 版本不支持**：请安装 JDK 25，并通过 `JAVA_HOME` 指定。
- **构建或测试卡在下载依赖**：请检查网络是否可以访问依赖下载源。
- **日志中出现注入失败**：请确认 Minecraft、Fabric Loader 与 Fabric API 的版本满足环境要求。
- **配置文件损坏**：模组会把它备份为 `config/randrop.json.broken`，在日志和重载命令中给出提示，并继续使用当前生效的配置。
- **日志位置**：自动测试的日志直接输出到终端；手动运行服务端时，日志位于 `run/logs/latest.log`。

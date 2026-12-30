package dev.laffey.randrop;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Registers the op-only {@code /randrop} command tree (status, reload, set).
 */
public final class RandDropCommand {
    private static boolean registered;

    private RandDropCommand() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                registerCommands(dispatcher));
    }

    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("randrop")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("status")
                        .executes(RandDropCommand::status))
                .then(Commands.literal("reload")
                        .executes(RandDropCommand::reload))
                .then(Commands.literal("set")
                        .then(boolKey("dropEnabled", (config, value) -> config.dropEnabled = value))
                        .then(boolKey("dropCopperOnly", (config, value) -> config.dropCopperOnly = value))
                        .then(stringKey("dropScope", (config, value) -> config.dropScope = value))
                        .then(stringKey("dropStyle", (config, value) -> config.dropStyle = value))
                        .then(doubleKey("dropChance", (config, value) -> config.dropChance = value))
                        .then(intKey("dropCount", (config, value) -> config.dropCount = value))
                        .then(listKey("dropBlacklist", (config, value) -> config.dropBlacklist = value))
                        .then(listKey("dropWhitelist", (config, value) -> config.dropWhitelist = value))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> intKey(
            String key, java.util.function.ObjIntConsumer<RandDropConfig.Data> setter) {
        return Commands.literal(key)
                .then(Commands.argument("value", IntegerArgument.integer())
                        .executes(context -> {
                            int value = IntegerArgument.getInteger(context, "value");
                            RandDropConfig.update(config -> setter.accept(config, value));
                            return reportSet(context, key, String.valueOf(intValue(key)));
                        }));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> boolKey(
            String key, java.util.function.BiConsumer<RandDropConfig.Data, Boolean> setter) {
        return Commands.literal(key)
                .then(Commands.argument("value", BooleanArgument.bool())
                        .executes(context -> {
                            boolean value = BooleanArgument.getBool(context, "value");
                            RandDropConfig.update(config -> setter.accept(config, value));
                            return reportSet(context, key, String.valueOf(boolValue(key)));
                        }));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> stringKey(
            String key, java.util.function.BiConsumer<RandDropConfig.Data, String> setter) {
        return Commands.literal(key)
                .then(Commands.argument("value", StringArgument.string())
                        .executes(context -> {
                            String value = StringArgument.getString(context, "value");
                            RandDropConfig.update(config -> setter.accept(config, value));
                            return reportSet(context, key, stringValue(key));
                        }));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> doubleKey(
            String key, java.util.function.ObjDoubleConsumer<RandDropConfig.Data> setter) {
        return Commands.literal(key)
                .then(Commands.argument("value", DoubleArgument.doubleArg())
                        .executes(context -> {
                            double value = DoubleArgument.getDouble(context, "value");
                            RandDropConfig.update(config -> setter.accept(config, value));
                            return reportSet(context, key, String.valueOf(doubleValue(key)));
                        }));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> listKey(
            String key, java.util.function.BiConsumer<RandDropConfig.Data, String[]> setter) {
        return Commands.literal(key)
                .then(Commands.argument("value", StringArgument.greedyString())
                        .executes(context -> {
                            String raw = StringArgument.getString(context, "value");
                            List<String> entries = new ArrayList<>();
                            for (String part : raw.split(",")) {
                                String trimmed = part.trim();
                                if (!trimmed.isEmpty()) {
                                    entries.add(trimmed);
                                }
                            }
                            String[] value = entries.toArray(new String[0]);
                            RandDropConfig.update(config -> setter.accept(config, value));
                            return reportSet(context, key, "[" + String.join(",", listValue(key)) + "]");
                        }));
    }

    private static int intValue(String key) {
        RandDropConfig.Data config = RandDropConfig.get();
        return switch (key) {
            case "dropCount" -> config.dropCount;
            default -> 0;
        };
    }

    private static boolean boolValue(String key) {
        RandDropConfig.Data config = RandDropConfig.get();
        return switch (key) {
            case "dropEnabled" -> config.dropEnabled;
            case "dropCopperOnly" -> config.dropCopperOnly;
            default -> false;
        };
    }

    private static String stringValue(String key) {
        RandDropConfig.Data config = RandDropConfig.get();
        return switch (key) {
            case "dropScope" -> config.dropScope;
            case "dropStyle" -> config.dropStyle;
            default -> "";
        };
    }

    private static double doubleValue(String key) {
        RandDropConfig.Data config = RandDropConfig.get();
        return key.equals("dropChance") ? config.dropChance : 0.0D;
    }

    private static String[] listValue(String key) {
        RandDropConfig.Data config = RandDropConfig.get();
        return switch (key) {
            case "dropBlacklist" -> config.dropBlacklist;
            case "dropWhitelist" -> config.dropWhitelist;
            default -> new String[0];
        };
    }

    private static int reportSet(CommandContext<CommandSourceStack> context, String key, String value) {
        context.getSource().sendSuccess(() -> Component.literal("randrop." + key + " 已设置为 " + value), true);
        return 1;
    }

    private static int status(CommandContext<CommandSourceStack> context) {
        RandDropConfig.Data config = RandDropConfig.get();
        String message = String.format(Locale.ROOT,
                "randrop 状态: dropEnabled=%s | dropCopperOnly=%s | dropScope=%s | dropStyle=%s"
                        + " | dropChance=%s | dropCount=%d | dropBlacklist=[%s] | dropWhitelist=[%s]",
                config.dropEnabled, config.dropCopperOnly, config.dropScope, config.dropStyle,
                config.dropChance, config.dropCount, String.join(",", config.dropBlacklist),
                String.join(",", config.dropWhitelist));
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        boolean ok = RandDropConfig.reload();
        if (ok) {
            context.getSource().sendSuccess(() -> Component.literal("randrop 配置已重新加载"), true);
            return 1;
        }
        context.getSource().sendFailure(Component.literal(
                "randrop 配置文件损坏，已备份为 config/randrop.json.broken，继续沿用当前配置，当前有效配置已写回 config/randrop.json"));
        return 0;
    }
}

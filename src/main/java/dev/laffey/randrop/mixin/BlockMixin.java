package dev.laffey.randrop.mixin;

import dev.laffey.randrop.EntityDropTracker;
import dev.laffey.randrop.RandomDrop;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Rewrites the item list returned by {@code Block.getDrops} for block breaks
 * and suppresses {@code Block.popResource} during a replace-style death window.
 */
@Mixin(Block.class)
public abstract class BlockMixin {
    @Inject(
            method = "getDrops(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemInstance;)Ljava/util/List;",
            at = @At("RETURN"),
            cancellable = true
    )
    private static void randrop$modifyBlockDrops(BlockState state, ServerLevel level, BlockPos pos,
            BlockEntity blockEntity, Entity entity, ItemInstance tool,
            CallbackInfoReturnable<List<ItemStack>> cir) {
        cir.setReturnValue(RandomDrop.modifyBlockDrops(level, cir.getReturnValue()));
    }

    @Inject(
            method = "popResource(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void randrop$suppressPopResource(Level level, BlockPos pos, ItemStack stack,
            CallbackInfo ci) {
        if (EntityDropTracker.isDeathSuppressionActive()) {
            ci.cancel();
        }
    }

    @Inject(
            method = "popResourceFromFace(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void randrop$suppressPopResourceFromFace(Level level, BlockPos pos, Direction direction,
            ItemStack stack, CallbackInfo ci) {
        if (EntityDropTracker.isDeathSuppressionActive()) {
            ci.cancel();
        }
    }
}

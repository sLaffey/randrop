package dev.laffey.randrop.mixin;

import dev.laffey.randrop.RandomDrop;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.function.BiConsumer;

/** Wraps the per-block explosion drop consumer used by ServerExplosion. */
@Mixin(ServerExplosion.class)
public abstract class ServerExplosionMixin {
    @Redirect(
            method = "interactWithBlocks(Ljava/util/List;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/state/BlockState;onExplosionHit(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/Explosion;Ljava/util/function/BiConsumer;)V"
            )
    )
    private void randrop$wrapExplosionBlockDrops(BlockState state, ServerLevel level, BlockPos pos,
            Explosion explosion, BiConsumer<ItemStack, BlockPos> consumer) {
        RandomDrop.handleExplosionBlock(state, level, pos, explosion, consumer);
    }
}

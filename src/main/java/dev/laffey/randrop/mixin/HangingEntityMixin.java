package dev.laffey.randrop.mixin;

import dev.laffey.randrop.RandomDrop;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Covers the direct {@code ItemEntity} spawn in HangingEntity's override. */
@Mixin(HangingEntity.class)
public abstract class HangingEntityMixin {
    @Inject(
            method = "spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;F)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void randrop$suppressSpawn(ServerLevel level, ItemStack stack, float yOffset,
            CallbackInfoReturnable<ItemEntity> cir) {
        if (RandomDrop.isDropSuppressed((Entity) (Object) this)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(
            method = "spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;F)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("RETURN")
    )
    private void randrop$recordSpawn(ServerLevel level, ItemStack stack, float yOffset,
            CallbackInfoReturnable<ItemEntity> cir) {
        RandomDrop.recordDrop((Entity) (Object) this, cir.getReturnValue(), level);
    }
}

package dev.laffey.randrop.mixin;

import dev.laffey.randrop.RandomDrop;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Handles removal drops for non-living entities and records/cancels item
 * generation through the four {@code spawnAtLocation} overloads.
 */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(
            method = "remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V",
            at = @At("HEAD")
    )
    private void randrop$handleRemove(Entity.RemovalReason reason, CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        if (!(self instanceof LivingEntity)) {
            RandomDrop.onEntityRemove(self, reason);
        }
    }

    @Inject(
            method = "spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/ItemLike;)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void randrop$suppressSpawnItemLike(ServerLevel level, ItemLike item,
            CallbackInfoReturnable<ItemEntity> cir) {
        if (RandomDrop.isDropSuppressed((Entity) (Object) this)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(
            method = "spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/ItemLike;)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("RETURN")
    )
    private void randrop$recordSpawnItemLike(ServerLevel level, ItemLike item,
            CallbackInfoReturnable<ItemEntity> cir) {
        RandomDrop.recordDrop((Entity) (Object) this, cir.getReturnValue(), level);
    }

    @Inject(
            method = "spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void randrop$suppressSpawnStack(ServerLevel level, ItemStack stack,
            CallbackInfoReturnable<ItemEntity> cir) {
        if (RandomDrop.isDropSuppressed((Entity) (Object) this)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(
            method = "spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("RETURN")
    )
    private void randrop$recordSpawnStack(ServerLevel level, ItemStack stack,
            CallbackInfoReturnable<ItemEntity> cir) {
        RandomDrop.recordDrop((Entity) (Object) this, cir.getReturnValue(), level);
    }

    @Inject(
            method = "spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;F)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void randrop$suppressSpawnStackOffset(ServerLevel level, ItemStack stack, float yOffset,
            CallbackInfoReturnable<ItemEntity> cir) {
        if (RandomDrop.isDropSuppressed((Entity) (Object) this)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(
            method = "spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;F)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("RETURN")
    )
    private void randrop$recordSpawnStackOffset(ServerLevel level, ItemStack stack, float yOffset,
            CallbackInfoReturnable<ItemEntity> cir) {
        RandomDrop.recordDrop((Entity) (Object) this, cir.getReturnValue(), level);
    }

    @Inject(
            method = "spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void randrop$suppressSpawnStackOffsetVec(ServerLevel level, ItemStack stack, Vec3 offset,
            CallbackInfoReturnable<ItemEntity> cir) {
        if (RandomDrop.isDropSuppressed((Entity) (Object) this)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(
            method = "spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("RETURN")
    )
    private void randrop$recordSpawnStackOffsetVec(ServerLevel level, ItemStack stack, Vec3 offset,
            CallbackInfoReturnable<ItemEntity> cir) {
        RandomDrop.recordDrop((Entity) (Object) this, cir.getReturnValue(), level);
    }
}

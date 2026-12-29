package dev.laffey.randrop.mixin;

import dev.laffey.randrop.EntityDropTracker;
import dev.laffey.randrop.RandomDrop;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carries the source entity through {@code dropContents} into
 * {@code dropItemStack}, records spawned item entities, and cancels drops for
 * suppressed entities.
 */
@Mixin(net.minecraft.world.Containers.class)
public abstract class ContainersMixin {
    @Inject(
            method = "dropContents(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/Container;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void randrop$guardDropContents(Level level, Entity entity, Container container,
            CallbackInfo ci) {
        if (!(level instanceof ServerLevel)) {
            return;
        }
        if (RandomDrop.isDropSuppressed(entity)) {
            ci.cancel();
            return;
        }
        if (entity != null) {
            EntityDropTracker.pushContainerSource(entity);
        }
    }

    @Inject(
            method = "dropContents(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/Container;)V",
            at = @At("RETURN")
    )
    private static void randrop$releaseDropContents(Level level, Entity entity, Container container,
            CallbackInfo ci) {
        if (level instanceof ServerLevel && entity != null) {
            EntityDropTracker.popContainerSource();
        }
    }

    @Inject(
            method = "dropItemStack(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void randrop$guardDropItemStack(Level level, double x, double y, double z,
            ItemStack stack, CallbackInfo ci) {
        if (!(level instanceof ServerLevel)) {
            return;
        }
        Entity source = EntityDropTracker.currentContainerSource();
        if (source != null && RandomDrop.isDropSuppressed(source)) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "dropItemStack(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"
            )
    )
    private static boolean randrop$recordDroppedItem(Level level, Entity entity) {
        if (level instanceof ServerLevel && entity instanceof ItemEntity item) {
            RandomDrop.recordDrop(EntityDropTracker.currentContainerSource(), item, (ServerLevel) level);
        }
        return level.addFreshEntity(entity);
    }
}

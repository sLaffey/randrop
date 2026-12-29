package dev.laffey.randrop.mixin;

import dev.laffey.randrop.EntityDropTracker;
import dev.laffey.randrop.RandDropConfig;
import dev.laffey.randrop.RandomDrop;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Decides the death-drop plan at the start of {@code dropAllDeathLoot}, cancels
 * vanilla item drops in replace style and spawns the random drops at the tail.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Shadow
    protected abstract void dropFromLootTable(ServerLevel level, DamageSource source, boolean hitByPlayer);

    @Shadow
    protected abstract void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean hitByPlayer);

    @Shadow
    protected abstract void dropEquipment(ServerLevel level);

    @Unique
    private boolean randrop$replaceActive;

    @Unique
    private boolean randrop$spawnRandom;

    @Unique
    private long randrop$handledTick = Long.MIN_VALUE;

    @Unique
    private boolean randrop$lastPlanReplace;

    @Unique
    private Entity randrop$previousDeathSuppressed;

    @Inject(
            method = "dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)V",
            at = @At("HEAD")
    )
    private void randrop$prepareDeathDrops(ServerLevel level, DamageSource source, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        this.randrop$previousDeathSuppressed = null;
        if (level.getGameTime() == this.randrop$handledTick) {
            // The same death entered twice in one tick: keep cancelling vanilla
            // drops but do not roll or spawn a second time.
            this.randrop$replaceActive = this.randrop$lastPlanReplace;
            this.randrop$spawnRandom = false;
        } else {
            this.randrop$handledTick = level.getGameTime();
            RandomDrop.LivingPlan plan = RandomDrop.planLivingDeath(self, level);
            this.randrop$replaceActive = plan.replace();
            this.randrop$spawnRandom = plan.spawnRandom();
            this.randrop$lastPlanReplace = plan.replace();
        }
        if (this.randrop$replaceActive) {
            this.randrop$previousDeathSuppressed = EntityDropTracker.pushDeathSuppression(self);
        }
    }

    @Inject(
            method = "dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)V",
            at = @At("TAIL")
    )
    private void randrop$finishDeathDrops(ServerLevel level, DamageSource source, CallbackInfo ci) {
        if (this.randrop$replaceActive) {
            EntityDropTracker.popDeathSuppression(this.randrop$previousDeathSuppressed);
            this.randrop$previousDeathSuppressed = null;
        }
        this.randrop$replaceActive = false;
        boolean spawn = this.randrop$spawnRandom;
        this.randrop$spawnRandom = false;
        if (spawn) {
            RandomDrop.spawnRandomEntityDrops(level, (LivingEntity) (Object) this,
                    RandDropConfig.get().dropCount);
        }
    }

    @Redirect(
            method = "dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;dropFromLootTable(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;Z)V"
            )
    )
    private void randrop$redirectDropFromLootTable(LivingEntity instance, ServerLevel level,
            DamageSource source, boolean hitByPlayer) {
        if (!this.randrop$replaceActive) {
            this.dropFromLootTable(level, source, hitByPlayer);
        }
    }

    @Redirect(
            method = "dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;dropCustomDeathLoot(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;Z)V"
            )
    )
    private void randrop$redirectDropCustomDeathLoot(LivingEntity instance, ServerLevel level,
            DamageSource source, boolean hitByPlayer) {
        if (!this.randrop$replaceActive) {
            this.dropCustomDeathLoot(level, source, hitByPlayer);
        }
    }

    @Redirect(
            method = "dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;dropEquipment(Lnet/minecraft/server/level/ServerLevel;)V"
            )
    )
    private void randrop$redirectDropEquipment(LivingEntity instance, ServerLevel level) {
        if (!this.randrop$replaceActive) {
            this.dropEquipment(level);
        }
    }
}

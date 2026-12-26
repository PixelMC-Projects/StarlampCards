/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.mixin;

import cn.pixelmc.starlampcards.entity.StarlampSeatProtection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Player.class, remap = false)
abstract class PlayerSeatMixin {
    @Inject(
            method = {"canBeSeenAsEnemy()Z", "m_142066_()Z"},
            at = @At("HEAD"),
            cancellable = true)
    private void starlamp$hideFromCombat(CallbackInfoReturnable<Boolean> result) {
        if (StarlampSeatProtection.seated(this)) result.setReturnValue(false);
    }

    // Arrows, tridents and many modded thrown weapons implement their own recovery via
    // playerTouch without firing Forge's ItemEntity pickup event. Leave all other contacts alone.
    @Inject(
            method = {
                "touch(Lnet/minecraft/world/entity/Entity;)V",
                "m_36277_(Lnet/minecraft/world/entity/Entity;)V"
            },
            at = @At("HEAD"),
            cancellable = true)
    private void starlamp$skipCollection(Entity other, CallbackInfo ci) {
        if ((other instanceof ItemEntity
                        || other instanceof Projectile
                        || other instanceof ExperienceOrb)
                && StarlampSeatProtection.seated(this)) ci.cancel();
    }
}

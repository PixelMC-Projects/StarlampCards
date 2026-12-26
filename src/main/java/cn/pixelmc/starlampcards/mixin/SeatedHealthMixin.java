/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.mixin;

import cn.pixelmc.starlampcards.entity.StarlampSeatProtection;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LivingEntity.class, remap = false)
abstract class SeatedHealthMixin {
    // Some spells assign health directly. Preserve healing and legitimate max-health clamps.
    @Inject(
            method = {"setHealth(F)V", "m_21153_(F)V"},
            at = @At("HEAD"),
            cancellable = true)
    private void starlamp$guardDirectLoss(float next, CallbackInfo ci) {
        if (!StarlampSeatProtection.seated(this)) return;
        LivingEntity self = (LivingEntity) (Object) this;
        if (next < Math.min(self.getHealth(), self.getMaxHealth())
                && !StarlampSeatProtection.inCommand()) ci.cancel();
    }
}

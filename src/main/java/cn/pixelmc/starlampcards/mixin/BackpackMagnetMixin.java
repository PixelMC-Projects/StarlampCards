/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.mixin;

import cn.pixelmc.starlampcards.entity.StarlampSeatProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sophisticated Core magnets insert directly, including storage extensions. Only pause the
 * wearer's magnet. A placed pack or somebody else's magnet can still pick up the same item. */
@Pseudo
@Mixin(
        targets = "net.p3pp3rf1y.sophisticatedcore.upgrades.magnet.MagnetUpgradeWrapper",
        priority = 1050,
        remap = false)
abstract class BackpackMagnetMixin {
    @Inject(
            method =
                    "tick(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void starlamp$pauseWornMagnet(
            Entity wearer, Level level, BlockPos pos, CallbackInfo ci) {
        if (StarlampSeatProtection.seated(wearer)) ci.cancel();
    }
}

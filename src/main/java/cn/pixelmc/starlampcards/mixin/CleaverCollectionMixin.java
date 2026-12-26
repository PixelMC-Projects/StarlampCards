/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.mixin;

import cn.pixelmc.starlampcards.entity.StarlampSeatProtection;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shada delivers into the owner's item handler. Let it follow its owner without collecting
 * anything, and keep any item already carried for normal delivery after dismount. */
@Pseudo
@Mixin(targets = "com.example.chaotic_world_content.shada.CleaverItemCollection", remap = false)
abstract class CleaverCollectionMixin {
    @Inject(
            method = "tick(Lnet/minecraft/server/level/ServerPlayer;)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void starlamp$holdDelivery(ServerPlayer owner, CallbackInfoReturnable<Boolean> result) {
        if (StarlampSeatProtection.seated(owner)) result.setReturnValue(false);
    }
}

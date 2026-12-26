/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.mixin;

import cn.pixelmc.starlampcards.client.StarlampTableScreen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** BoccHUD draws its info lines even after ForgeGui returns early. Leave other MaFgLib
 * renderers, world overlays and user preferences alone. */
@Pseudo
@Mixin(targets = "fi.dy.masa.minihud.event.RenderHandler", remap = false)
abstract class MiniHudOverlayMixin {
    @Inject(
            method = "onRenderGameOverlayPost(Lnet/minecraft/client/gui/GuiGraphics;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void starlamp$clearSeatDial(GuiGraphics graphics, CallbackInfo ci) {
        if (Minecraft.getInstance().screen instanceof StarlampTableScreen) ci.cancel();
    }
}

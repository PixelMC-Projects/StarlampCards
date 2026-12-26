/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client;

import cn.pixelmc.starlampcards.client.render.StarlampCardTableRenderer;
import cn.pixelmc.starlampcards.registry.StarlampRegistry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderHighlightEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Client-only wiring for Starlamp Cards:
 *
 * <ul>
 *   <li>Registers the 3D tabletop BlockEntityRenderer and NoopRenderer for the invisible chair seat
 *       entity.
 *   <li>Suppresses ALL vanilla HUD overlays (F1-style) while {@link StarlampTableScreen} is active.
 *   <li>Safely releases cached Skija player skin head images on client logout and resource pack
 *       reloads.
 * </ul>
 */
public final class StarlampClientSetup {
    private StarlampClientSetup() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(StarlampClientSetup::onClientSetup);
        modBus.addListener(StarlampClientSetup::onRegisterRenderers);
        MinecraftForge.EVENT_BUS.addListener(StarlampClientSetup::onClientLogin);
        modBus.addListener(StarlampClientSetup::onRegisterReloadListeners);
        MinecraftForge.EVENT_BUS.addListener(
                EventPriority.HIGHEST, StarlampClientSetup::onRenderGuiPre);
        MinecraftForge.EVENT_BUS.addListener(StarlampClientSetup::onRenderHand);
        MinecraftForge.EVENT_BUS.addListener(StarlampClientSetup::onRenderBlockHighlight);
        MinecraftForge.EVENT_BUS.addListener(StarlampClientSetup::onClientLogout);
    }

    private static void onRenderHand(RenderHandEvent event) {
        if (Minecraft.getInstance().screen instanceof StarlampTableScreen) event.setCanceled(true);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(StarlampSkijaBlitter::prime);
    }

    private static void onClientLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        StarlampSkijaBlitter.prime();
    }

    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(
                StarlampRegistry.STARLAMP_CARD_TABLE_BE.get(), StarlampCardTableRenderer::new);
        event.registerEntityRenderer(
                StarlampRegistry.STARLAMP_SEAT_ENTITY.get(), NoopRenderer::new);
    }

    private static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(
                (ResourceManagerReloadListener) resourceManager -> StarlampSkinCache.clear());
    }

    // Some health overlays draw during individual overlay callbacks, before cancellation.
    // Skip the HUD pass only for our screen. Leave the player's F1 preference untouched.
    private static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        if (Minecraft.getInstance().screen instanceof StarlampTableScreen) {
            event.setCanceled(true);
        }
    }

    /** Hides the black wireframe block selection outline on the tabletop while seated & playing. */
    private static void onRenderBlockHighlight(RenderHighlightEvent.Block event) {
        if (Minecraft.getInstance().screen instanceof StarlampTableScreen) {
            event.setCanceled(true);
        }
    }

    private static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        StarlampSkijaBlitter.discardIdle();
        StarlampClientState.clearLocal();
        StarlampSkinCache.clear();
    }
}

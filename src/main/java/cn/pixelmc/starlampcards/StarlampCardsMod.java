/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards;

import cn.pixelmc.starlampcards.client.StarlampClientSetup;
import cn.pixelmc.starlampcards.network.StarlampNetwork;
import cn.pixelmc.starlampcards.registry.StarlampRegistry;

import com.mojang.logging.LogUtils;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

import org.slf4j.Logger;

/** Standalone Forge 1.20.1 entrypoint for Starlamp Cards (星灯纸牌). */
@Mod(StarlampCardsMod.MOD_ID)
public final class StarlampCardsMod {
    public static final String MOD_ID = "starlampcards";
    public static final Logger LOGGER = LogUtils.getLogger();

    public StarlampCardsMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        StarlampRegistry.register(modBus);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(
                cn.pixelmc.starlampcards.stats.StarlampManagerBridge::tick);
        modBus.addListener(this::onCommonSetup);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> StarlampClientSetup.register(modBus));
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(StarlampNetwork::register);
    }
}

/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.render;

import cn.pixelmc.starlampcards.StarlampCardsMod;
import cn.pixelmc.starlampcards.client.ui.StarlampCardArt;
import cn.pixelmc.starlampcards.client.ui.StarlampDraw;
import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;

import com.mojang.blaze3d.platform.NativeImage;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.impl.Library;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

/**
 * Generates & caches crisp 256x368 Skija-rendered card textures as native Minecraft DynamicTextures
 * so the 3D tabletop discard pile renders with full world lighting, shaders, and zero per-frame
 * overhead.
 */
public final class StarlampCardTextureCache {
    private static final int TEX_W = 256;
    private static final int TEX_H = 368;

    private static final Map<String, ResourceLocation> CACHE = new HashMap<>();
    private static boolean skijaLoaded;
    private static StarlampDraw draw;

    private StarlampCardTextureCache() {}

    public static ResourceLocation getCardTexture(
            @Nullable StarlampCard card, @Nullable CardColor chosenWildSuit) {
        String key;
        if (card == null) {
            key = "card_back";
        } else {
            String suitSuffix =
                    (card.isWild() && chosenWildSuit != null && chosenWildSuit != CardColor.WILD)
                            ? ("_" + chosenWildSuit.name().toLowerCase(Locale.ROOT))
                            : "";
            key =
                    ("card_"
                                    + card.color().name()
                                    + "_"
                                    + card.kind().name()
                                    + "_"
                                    + card.number()
                                    + suitSuffix)
                            .toLowerCase(Locale.ROOT);
        }
        return CACHE.computeIfAbsent(key, k -> bakeTexture(k, card, chosenWildSuit));
    }

    private static ResourceLocation bakeTexture(
            String key, @Nullable StarlampCard card, @Nullable CardColor chosenWildSuit) {
        if (!skijaLoaded) {
            Library.load();
            skijaLoaded = true;
        }
        if (draw == null) {
            draw = new StarlampDraw();
        }

        ByteBuffer buf = MemoryUtil.memAlloc(TEX_W * TEX_H * 4);
        try {
            ImageInfo info =
                    new ImageInfo(TEX_W, TEX_H, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL);
            try (Surface surface =
                    Surface.makeRasterDirect(info, MemoryUtil.memAddress(buf), (long) TEX_W * 4L)) {
                Canvas c = surface.getCanvas();
                c.clear(0x00000000);
                // Small 6px padding keeps outer card rim anti-aliased cleanly on the 3D quad
                if (card == null) {
                    StarlampCardArt.drawCardBack(c, draw, 6f, 6f, TEX_W - 12f, TEX_H - 12f);
                } else {
                    StarlampCardArt.drawCard(
                            c,
                            draw,
                            card,
                            chosenWildSuit,
                            6f,
                            6f,
                            TEX_W - 12f,
                            TEX_H - 12f,
                            true,
                            false);
                }
            }

            NativeImage img = new NativeImage(NativeImage.Format.RGBA, TEX_W, TEX_H, false);
            for (int y = 0; y < TEX_H; y++) {
                int rowBase = y * TEX_W * 4;
                for (int x = 0; x < TEX_W; x++) {
                    int idx = rowBase + x * 4;
                    int r = buf.get(idx) & 0xFF;
                    int g = buf.get(idx + 1) & 0xFF;
                    int b = buf.get(idx + 2) & 0xFF;
                    int a = buf.get(idx + 3) & 0xFF;
                    // NativeImage stores ABGR little-endian int
                    int abgr = (a << 24) | (b << 16) | (g << 8) | r;
                    img.setPixelRGBA(x, y, abgr);
                }
            }

            DynamicTexture dyn = new DynamicTexture(img);
            ResourceLocation loc = new ResourceLocation(StarlampCardsMod.MOD_ID, "dynamic/" + key);
            Minecraft.getInstance().getTextureManager().register(loc, dyn);
            return loc;
        } finally {
            MemoryUtil.memFree(buf);
        }
    }
}

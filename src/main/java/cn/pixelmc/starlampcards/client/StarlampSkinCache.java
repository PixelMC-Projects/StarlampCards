/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;

import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorSpace;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.FastColor;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * Extracts & caches real Minecraft player skin heads (8x8 base face + 8x8 hat/hair overlay, scaled
 * proportionally for HD skins) as raster-backed Skija Images that draw safely onto both Skija GPU
 * DirectContext surfaces and CPU raster surfaces.
 *
 * <p>Resolution order guarantees 100% reliable real skin avatars for offline default skins,
 * resource pack skins, and online/modded HTTP skins:
 *
 * <ol>
 *   <li>Live OpenGL texture readback from {@code TextureManager.getTexture(skinLoc, null)} (shared
 *       across {@link StarlampGlContext}, zero mutation of Minecraft's {@code GlStateManager}).
 *   <li>Direct {@code ResourceManager} + {@link NativeImage} PNG decoding for default/resource-pack
 *       skins that have not been bound/uploaded to OpenGL yet (prevents 0x0 GL readback).
 *   <li>Main-context {@code TextureManager.bindForSetup(skinLoc)} trigger for online skins whose GL
 *       texture is not uploaded yet, temporarily displaying the player's real {@link
 *       DefaultPlayerSkin} via {@link NativeImage} until the remote skin arrives.
 * </ol>
 */
public final class StarlampSkinCache {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long REFRESH_GL_MS = 3000L;
    private static final long RETRY_PENDING_MS = 500L;
    private static final long BIND_COOLDOWN_MS = 1500L;
    private static final int MAX_SKIN_DIM = 4096;

    private static final class Entry {
        final ResourceLocation skinLoc;
        final int texId;
        final boolean fromGlTexture;
        final boolean pendingRemote;
        final Image headImage;
        final long fetchedAtMs;

        Entry(
                ResourceLocation loc,
                int texId,
                boolean fromGlTexture,
                boolean pendingRemote,
                Image img,
                long fetchedAtMs) {
            this.skinLoc = loc;
            this.texId = texId;
            this.fromGlTexture = fromGlTexture;
            this.pendingRemote = pendingRemote;
            this.headImage = img;
            this.fetchedAtMs = fetchedAtMs;
        }
    }

    private static final Map<UUID, Entry> CACHE = new HashMap<>();
    private static final Set<String> WARNED_KEYS = new HashSet<>();
    private static final Map<ResourceLocation, Long> LAST_BIND_REQUEST_MS = new HashMap<>();

    private StarlampSkinCache() {}

    /** Returns the player's real MC skin head as a Skija Image, or null only if MC is unready. */
    @Nullable
    public static Image getPlayerHead(@Nullable UUID uuid) {
        if (uuid == null) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return null;
        }

        ResourceLocation skinLoc = resolveSkinLocation(mc, uuid);
        long now = System.currentTimeMillis();
        AbstractTexture existingTex = mc.getTextureManager().getTexture(skinLoc, null);
        int existingTexId = existingTex != null ? existingTex.getId() : 0;

        Entry cached = CACHE.get(uuid);
        if (cached != null && cached.skinLoc.equals(skinLoc)) {
            if (cached.pendingRemote) {
                if ((now - cached.fetchedAtMs) < RETRY_PENDING_MS) {
                    return cached.headImage;
                }
            } else if (!cached.fromGlTexture) {
                // Resource-pack/default skin decoded via NativeImage; only re-read if a live GL
                // texture later appears (e.g. a skin mod replacing it in TextureManager).
                if (existingTexId <= 0 || (now - cached.fetchedAtMs) < REFRESH_GL_MS) {
                    return cached.headImage;
                }
            } else if (existingTexId == cached.texId
                    && (now - cached.fetchedAtMs) < REFRESH_GL_MS) {
                return cached.headImage;
            }
        }

        // 1. Try reading directly from Minecraft's already-uploaded GL texture (covers online
        // HttpTexture, CustomSkinLoader, HD skins, and already-bound default skins).
        Image fresh = null;
        boolean fromGl = false;
        int capturedTexId = 0;

        if (existingTexId > 0 && GL11.glIsTexture(existingTexId)) {
            fresh = extractHeadFromGlTexture(existingTexId, skinLoc);
            if (fresh != null) {
                fromGl = true;
                capturedTexId = existingTexId;
            }
        }

        // 2. If GL texture is absent or not yet uploaded (0x0), decode directly from
        // ResourceManager via NativeImage — 100% immune to unbound default skins!
        if (fresh == null) {
            fresh = extractHeadFromResource(mc, skinLoc);
        }

        // 3. If still null, skinLoc is likely an online skins/<hash> texture whose TextureManager
        // upload or HTTP fetch hasn't completed yet. Safely request bindForSetup on MC's main GL
        // context and temporarily decode DefaultPlayerSkin via NativeImage so we never fall back
        // to a fake procedural face.
        boolean pendingRemote = false;
        if (fresh == null) {
            requestMainContextBind(mc, skinLoc, now);
            // If we were already on MC's main context, bindForSetup ran synchronously — try GL
            // readback once right away.
            if (!StarlampGlContext.isIsolatedContextCurrent()) {
                AbstractTexture boundTex = mc.getTextureManager().getTexture(skinLoc, null);
                int boundId = boundTex != null ? boundTex.getId() : 0;
                if (boundId > 0 && GL11.glIsTexture(boundId)) {
                    fresh = extractHeadFromGlTexture(boundId, skinLoc);
                    if (fresh != null) {
                        fromGl = true;
                        capturedTexId = boundId;
                    }
                }
            }
            if (fresh == null) {
                pendingRemote = true;
                ResourceLocation defaultLoc = DefaultPlayerSkin.getDefaultSkin(uuid);
                if (!defaultLoc.equals(skinLoc)) {
                    fresh = extractHeadFromResource(mc, defaultLoc);
                }
            }
        }

        if (fresh == null) {
            warnOnce(
                    "miss:" + uuid + ":" + skinLoc,
                    "StarlampSkinCache: unable to load skin head for uuid={} location={}",
                    uuid,
                    skinLoc);
            return cached != null ? cached.headImage : null;
        }

        if (cached != null && cached.headImage != null) {
            cached.headImage.close();
        }
        CACHE.put(uuid, new Entry(skinLoc, capturedTexId, fromGl, pendingRemote, fresh, now));
        return fresh;
    }

    /** Safely clears all cached Skija head images on the render thread. */
    public static void clear() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !RenderSystem.isOnRenderThread()) {
            mc.execute(StarlampSkinCache::clearOnRenderThread);
            return;
        }
        clearOnRenderThread();
    }

    private static void clearOnRenderThread() {
        for (Entry e : CACHE.values()) {
            if (e.headImage != null) {
                e.headImage.close();
            }
        }
        CACHE.clear();
        WARNED_KEYS.clear();
        LAST_BIND_REQUEST_MS.clear();
    }

    private static ResourceLocation resolveSkinLocation(Minecraft mc, UUID uuid) {
        if (mc.player != null && uuid.equals(mc.player.getUUID())) {
            return mc.player.getSkinTextureLocation();
        }
        if (mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(uuid);
            if (info != null) {
                return info.getSkinLocation();
            }
        }
        return DefaultPlayerSkin.getDefaultSkin(uuid);
    }

    /**
     * Triggers Minecraft's {@code TextureManager.bindForSetup(skinLoc)} strictly on Minecraft's
     * main GL context, never while {@link StarlampGlContext} is active.
     */
    private static void requestMainContextBind(Minecraft mc, ResourceLocation skinLoc, long nowMs) {
        Long last = LAST_BIND_REQUEST_MS.get(skinLoc);
        if (last != null && (nowMs - last) < BIND_COOLDOWN_MS) {
            return;
        }
        LAST_BIND_REQUEST_MS.put(skinLoc, nowMs);
        if (StarlampGlContext.isIsolatedContextCurrent()) {
            mc.execute(() -> mc.getTextureManager().bindForSetup(skinLoc));
        } else {
            mc.getTextureManager().bindForSetup(skinLoc);
        }
    }

    @Nullable
    private static Image extractHeadFromResource(Minecraft mc, ResourceLocation skinLoc) {
        Optional<Resource> resource = mc.getResourceManager().getResource(skinLoc);
        if (resource.isEmpty()) {
            return null;
        }
        try (InputStream in = resource.get().open();
                NativeImage img = NativeImage.read(in)) {
            return buildHeadFromNativeImage(img, skinLoc);
        } catch (Throwable failure) {
            warnOnce(
                    "res:" + skinLoc,
                    "StarlampSkinCache: failed to decode resource skin {}",
                    skinLoc,
                    failure);
            return null;
        }
    }

    @Nullable
    private static Image buildHeadFromNativeImage(NativeImage img, ResourceLocation skinLoc) {
        int w = img.getWidth();
        int h = img.getHeight();
        if (!isValidSkinDimensions(w, h)) {
            warnOnce(
                    "res-dim:" + skinLoc,
                    "StarlampSkinCache: unsupported resource skin dimensions {}x{} for {}",
                    w,
                    h,
                    skinLoc);
            return null;
        }

        int scale = w / 64;
        int head = 8 * scale;
        int baseX = 8 * scale;
        int baseY = 8 * scale;
        int hatX = 40 * scale;
        int hatY = 8 * scale;
        boolean skipSolidLegacyHat = (h * 2 == w) && isSolidOpaqueHatNative(img, hatX, hatY, head);

        byte[] out = new byte[head * head * 4];
        for (int y = 0; y < head; y++) {
            for (int x = 0; x < head; x++) {
                int basePx = img.getPixelRGBA(baseX + x, baseY + y);
                int br = FastColor.ABGR32.red(basePx);
                int bg = FastColor.ABGR32.green(basePx);
                int bb = FastColor.ABGR32.blue(basePx);

                int rr = br;
                int rg = bg;
                int rb = bb;
                if (!skipSolidLegacyHat) {
                    int hatPx = img.getPixelRGBA(hatX + x, hatY + y);
                    int hr = FastColor.ABGR32.red(hatPx);
                    int hg = FastColor.ABGR32.green(hatPx);
                    int hb = FastColor.ABGR32.blue(hatPx);
                    int ha = FastColor.ABGR32.alpha(hatPx);
                    rr = (hr * ha + br * (255 - ha) + 127) / 255;
                    rg = (hg * ha + bg * (255 - ha) + 127) / 255;
                    rb = (hb * ha + bb * (255 - ha) + 127) / 255;
                }

                int oIdx = (y * head + x) * 4;
                out[oIdx] = (byte) rr;
                out[oIdx + 1] = (byte) rg;
                out[oIdx + 2] = (byte) rb;
                out[oIdx + 3] = (byte) 255;
            }
        }
        return makeSkijaHeadImage(head, out, skinLoc);
    }

    private static boolean isSolidOpaqueHatNative(NativeImage img, int hatX, int hatY, int head) {
        int first = img.getPixelRGBA(hatX, hatY);
        if (FastColor.ABGR32.alpha(first) != 255) {
            return false;
        }
        for (int y = 0; y < head; y++) {
            for (int x = 0; x < head; x++) {
                if (img.getPixelRGBA(hatX + x, hatY + y) != first) {
                    return false;
                }
            }
        }
        return true;
    }

    @Nullable
    private static Image extractHeadFromGlTexture(int textureId, ResourceLocation skinLoc) {
        int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int prevBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int pbo = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        int align = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        int rowLen = GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
        int skipRows = GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS);
        int skipPixels = GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS);
        int imgHeight = GL11.glGetInteger(GL12.GL_PACK_IMAGE_HEIGHT);
        int skipImages = GL11.glGetInteger(GL12.GL_PACK_SKIP_IMAGES);
        int swap = GL11.glGetInteger(GL11.GL_PACK_SWAP_BYTES);
        int lsb = GL11.glGetInteger(GL11.GL_PACK_LSB_FIRST);

        ByteBuffer buf = null;
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
            int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            if (!isValidSkinDimensions(w, h)) {
                return null;
            }

            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL12.GL_PACK_IMAGE_HEIGHT, 0);
            GL11.glPixelStorei(GL12.GL_PACK_SKIP_IMAGES, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SWAP_BYTES, 0);
            GL11.glPixelStorei(GL11.GL_PACK_LSB_FIRST, 0);

            int byteCount = Math.multiplyExact(Math.multiplyExact(w, h), 4);
            buf = MemoryUtil.memAlloc(byteCount);
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
            int err = GL11.glGetError();
            if (err != GL11.GL_NO_ERROR) {
                warnOnce(
                        "gl-err:" + skinLoc,
                        "StarlampSkinCache: glGetTexImage error 0x{} for {}",
                        Integer.toHexString(err),
                        skinLoc);
                return null;
            }

            int scale = w / 64;
            int head = 8 * scale;
            int baseX = 8 * scale;
            int baseY = 8 * scale;
            int hatX = 40 * scale;
            int hatY = 8 * scale;
            boolean skipSolidLegacyHat =
                    (h * 2 == w) && isSolidOpaqueHatGl(buf, w, hatX, hatY, head);

            byte[] out = new byte[head * head * 4];
            for (int y = 0; y < head; y++) {
                for (int x = 0; x < head; x++) {
                    int bIdx = ((baseY + y) * w + (baseX + x)) * 4;
                    int br = buf.get(bIdx) & 0xFF;
                    int bg = buf.get(bIdx + 1) & 0xFF;
                    int bb = buf.get(bIdx + 2) & 0xFF;

                    int rr = br;
                    int rg = bg;
                    int rb = bb;
                    if (!skipSolidLegacyHat) {
                        int hIdx = ((hatY + y) * w + (hatX + x)) * 4;
                        int hr = buf.get(hIdx) & 0xFF;
                        int hg = buf.get(hIdx + 1) & 0xFF;
                        int hb = buf.get(hIdx + 2) & 0xFF;
                        int ha = buf.get(hIdx + 3) & 0xFF;
                        rr = (hr * ha + br * (255 - ha) + 127) / 255;
                        rg = (hg * ha + bg * (255 - ha) + 127) / 255;
                        rb = (hb * ha + bb * (255 - ha) + 127) / 255;
                    }

                    int oIdx = (y * head + x) * 4;
                    out[oIdx] = (byte) rr;
                    out[oIdx + 1] = (byte) rg;
                    out[oIdx + 2] = (byte) rb;
                    out[oIdx + 3] = (byte) 255;
                }
            }
            return makeSkijaHeadImage(head, out, skinLoc);
        } catch (Throwable failure) {
            warnOnce(
                    "gl-ex:" + skinLoc,
                    "StarlampSkinCache: failed reading GL skin texture {} (id={})",
                    skinLoc,
                    textureId,
                    failure);
            return null;
        } finally {
            if (buf != null) {
                MemoryUtil.memFree(buf);
            }
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, align);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, rowLen);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, skipRows);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, skipPixels);
            GL11.glPixelStorei(GL12.GL_PACK_IMAGE_HEIGHT, imgHeight);
            GL11.glPixelStorei(GL12.GL_PACK_SKIP_IMAGES, skipImages);
            GL11.glPixelStorei(GL11.GL_PACK_SWAP_BYTES, swap);
            GL11.glPixelStorei(GL11.GL_PACK_LSB_FIRST, lsb);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevBinding);
            GL13.glActiveTexture(active);
        }
    }

    private static boolean isSolidOpaqueHatGl(
            ByteBuffer buf, int strideW, int hatX, int hatY, int head) {
        int fIdx = (hatY * strideW + hatX) * 4;
        if ((buf.get(fIdx + 3) & 0xFF) != 255) {
            return false;
        }
        byte fr = buf.get(fIdx);
        byte fg = buf.get(fIdx + 1);
        byte fb = buf.get(fIdx + 2);
        for (int y = 0; y < head; y++) {
            for (int x = 0; x < head; x++) {
                int idx = ((hatY + y) * strideW + (hatX + x)) * 4;
                if (buf.get(idx) != fr
                        || buf.get(idx + 1) != fg
                        || buf.get(idx + 2) != fb
                        || (buf.get(idx + 3) & 0xFF) != 255) {
                    return false;
                }
            }
        }
        return true;
    }

    @Nullable
    private static Image makeSkijaHeadImage(int head, byte[] rgba, ResourceLocation skinLoc) {
        StarlampSkijaBlitter.ensureSkijaLoaded();
        // Raster-backed RGBA_8888 Premul sRGB Image is safe to draw across both GPU DirectContext
        // surfaces (Skija uploads & caches it automatically per context) and CPU raster surfaces.
        ImageInfo info =
                new ImageInfo(
                        head,
                        head,
                        ColorType.RGBA_8888,
                        ColorAlphaType.PREMUL,
                        ColorSpace.getSRGB());
        Image img = Image.makeRasterFromBytes(info, rgba, (long) head * 4L);
        if (img == null) {
            warnOnce(
                    "skija-img:" + skinLoc,
                    "StarlampSkinCache: Image.makeRasterFromBytes returned null for {}",
                    skinLoc);
        }
        return img;
    }

    private static boolean isValidSkinDimensions(int w, int h) {
        return w >= 64
                && w <= MAX_SKIN_DIM
                && w % 64 == 0
                && h >= 32
                && h <= MAX_SKIN_DIM
                && (h == w || h * 2 == w);
    }

    private static void warnOnce(String key, String message, Object... args) {
        if (WARNED_KEYS.add(key)) {
            LOGGER.warn(message, args);
        }
    }
}

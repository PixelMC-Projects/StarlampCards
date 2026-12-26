/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client;

import cn.pixelmc.starlampcards.client.ui.StarlampDraw;
import cn.pixelmc.starlampcards.client.ui.StarlampDeal;
import cn.pixelmc.starlampcards.client.ui.StarlampGlass;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;

import io.github.humbleui.skija.BackendRenderTarget;
import io.github.humbleui.skija.BackendTexture;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorSpace;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.FilterTileMode;
import io.github.humbleui.skija.GLTextureInfo;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageFilter;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.SurfaceOrigin;
import io.github.humbleui.skija.impl.Library;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import java.nio.ByteBuffer;
import java.util.function.BiConsumer;

/**
 * Hardware-accelerated Skija overlay blitter modeled after PixelMC-Hub's isolated shared-context
 * architecture:
 *
 * <ul>
 *   <li>Renders Skija directly on the GPU inside an isolated shared OpenGL 3.2 context ({@link
 *       StarlampGlContext}) into an owned RGBA8 offscreen texture + stencil FBO.
 *   <li>Synchronizes GPU-to-GPU via OpenGL fences (zero CPU pixel readback, zero {@code
 *       glTexSubImage2D}) and composites a single fullscreen quad with premultiplied alpha ({@code
 *       ONE, ONE_MINUS_SRC_ALPHA}) back on Minecraft's context — fully safe with Iris/shaders and
 *       PixelMC-Hub.
 *   <li>Gracefully degrades to an off-heap CPU raster blitter if an extreme driver cannot create a
 *       shared GL context or Skija GPU target.
 * </ul>
 */
public final class StarlampSkijaBlitter implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_FB_W = 3840;
    private static final int MAX_FB_H = 2160;
    private static final float QUARTER_BLUR_SIGMA = 3.6f;

    /**
     * Per-frame Skija paint callback receiving canvas, drawing primitives, and live glass engine.
     */
    @FunctionalInterface
    public interface FramePainter {
        void paint(Canvas canvas, StarlampDraw draw, StarlampGlass glass);
    }

    private static boolean libraryLoaded = false;
    // Accessed on the render thread. The parked context keeps shaders and fonts, but never
    // the player's hand, a world snapshot, a screen or a full-resolution render target.
    private static StarlampSkijaBlitter idle;

    static StarlampSkijaBlitter acquire() {
        StarlampSkijaBlitter next = idle;
        idle = null;
        return next == null ? new StarlampSkijaBlitter() : next;
    }

    static void discardIdle() {
        if (idle != null) idle.close();
        idle = null;
    }

    static void prime() {
        if (idle != null || GLFW.glfwGetCurrentContext() == 0) return;
        StarlampSkijaBlitter warm = new StarlampSkijaBlitter();
        try {
            ensureSkijaLoaded();
            warm.draw = new StarlampDraw();
            warm.glass = new StarlampGlass();
            Minecraft mc = Minecraft.getInstance();
            int width = mc == null || mc.getWindow() == null ? 1920 : mc.getWindow().getWidth();
            int height = mc == null || mc.getWindow() == null ? 1080 : mc.getWindow().getHeight();
            float pixelScale =
                    Math.max(
                            .75f,
                            Math.min(1.65f, Math.min(width * .46f / 880, height * .48f / 520)));
            warm.ensureGlContextOnGameThread();
            warm.glContext.enter();
            try {
                // Exercise the same downsample, blur and glass pipelines as a real lobby.
                // Read our own scratch target before painting it. Never sample the game.
                warm.ensureDirectContextAndTargetInContext(1316, 740, 1316, 740);
                warm.gpuSurface.getCanvas().clear(0);
                warm.directContext.flushAndSubmit(warm.gpuSurface);
                warm.paintGpuSurfaceInContext(
                        1316,
                        740,
                        1316,
                        740,
                        warm.gpuTexId,
                        1316,
                        740,
                        (c, d, g) -> StarlampDeal.warmUp(c, d, g, pixelScale));
                warm.draw.clearTableImages();
                warm.releaseGpuTargetInContext();
            } finally {
                warm.glContext.leave();
            }
            idle = warm;
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn(
                    "Skipping optional Starlamp prewarm; the screen will initialize on demand",
                    failure);
            warm.close();
        }
    }

    void park() {
        if (closed
                || idle != null
                || gpuFallback
                || glContext == null
                || GLFW.glfwGetCurrentContext() != glContext.gameWindow()) {
            close();
            return;
        }
        try {
            glContext.enter();
            try {
                draw.clearTableImages();
                glass.clearBackdrop();
                releaseGpuTargetInContext();
            } finally {
                glContext.leave();
            }
            idle = this;
        } catch (RuntimeException failure) {
            LOGGER.warn("Could not park the Starlamp renderer", failure);
            close();
        }
    }

    private StarlampDraw draw;
    private StarlampGlass glass;
    private boolean closed;
    private boolean gpuFallback;
    private boolean loggedGpuActive;
    private boolean backdropDisabled;

    // GPU isolated-context rendering resources
    private StarlampGlContext glContext;
    private DirectContext directContext;
    private BackendRenderTarget backendTarget;
    private Surface gpuSurface;
    private int gpuTexId;
    private int gpuFbo;
    private int gpuStencilRbo;
    private int gpuW;
    private int gpuH;

    // Cached 1/4-resolution GPU backdrop blur pipeline (reused across frames; zero per-frame alloc)
    private int backdropSrcFbo;
    private int backdropDownFbo;
    private int backdropDownTex;
    private int backdropW;
    private int backdropH;
    private BackendTexture backdropDownBackendTex;
    private Image backdropDownImage;
    private Surface backdropBlurSurface;
    private ImageFilter backdropBlurFilter;
    private Paint backdropBlurPaint;

    // Graceful CPU raster fallback resources (only allocated if GPU context creation fails)
    private Surface rasterSurface;
    private ByteBuffer pixelBuffer;
    private int rasterTexId;
    private int rasterW;
    private int rasterH;

    public static void ensureSkijaLoaded() {
        if (!libraryLoaded) {
            Library.load();
            libraryLoaded = true;
        }
    }

    /**
     * Backwards-compatible entry point delegating to {@link #renderAndBlit(int, int, float, float,
     * int, int, FramePainter)}.
     */
    public void renderAndBlit(
            int fbW,
            int fbH,
            float virtualW,
            float virtualH,
            int screenW,
            int screenH,
            BiConsumer<Canvas, StarlampDraw> painter) {
        if (painter == null) {
            return;
        }
        renderAndBlit(
                fbW,
                fbH,
                virtualW,
                virtualH,
                screenW,
                screenH,
                (canvas, d, g) -> painter.accept(canvas, d));
    }

    /**
     * Renders Skija vector content natively at exact 1:1 physical framebuffer pixels (fbW x fbH)
     * scaled cleanly from logical design space (virtualW x virtualH), with live 1/4-resolution GPU
     * blurred backdrop bound to {@link StarlampGlass}, then blits pixel-for-pixel across the
     * Minecraft viewport with zero bilinear blur.
     */
    public void renderAndBlit(
            int fbW,
            int fbH,
            float virtualW,
            float virtualH,
            int screenW,
            int screenH,
            FramePainter painter) {
        if (closed
                || painter == null
                || fbW <= 0
                || fbH <= 0
                || screenW <= 0
                || screenH <= 0
                || !Float.isFinite(virtualW)
                || virtualW <= 0f
                || !Float.isFinite(virtualH)
                || virtualH <= 0f) {
            return;
        }

        int safeW = Math.max(1, Math.min(MAX_FB_W, fbW));
        int safeH = Math.max(1, Math.min(MAX_FB_H, fbH));
        ensureSkijaLoaded();
        if (draw == null) {
            draw = new StarlampDraw();
        }
        if (glass == null) {
            glass = new StarlampGlass();
        }

        draw.setPixelScale(safeH / virtualH);
        if (!gpuFallback) {
            // Read Minecraft's main color texture handle on game thread (zero GL state mutation)
            int mcColorTex = 0;
            int mcTargetW = 0;
            int mcTargetH = 0;
            if (!backdropDisabled) {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.getMainRenderTarget() != null) {
                    RenderTarget mainTarget = mc.getMainRenderTarget();
                    mcColorTex = mainTarget.getColorTextureId();
                    mcTargetW = mainTarget.width;
                    mcTargetH = mainTarget.height;
                }
            }

            boolean gpuPrepared = false;
            try {
                ensureGlContextOnGameThread();
                glContext.enter();
                try {
                    ensureDirectContextAndTargetInContext(safeW, safeH, fbW, fbH);
                    gpuPrepared = true;
                    paintGpuSurfaceInContext(
                            safeW,
                            safeH,
                            virtualW,
                            virtualH,
                            mcColorTex,
                            mcTargetW,
                            mcTargetH,
                            painter);
                } finally {
                    glContext.leave();
                }
            } catch (Throwable failure) {
                if (gpuPrepared) {
                    throw failure;
                }
                LOGGER.warn(
                        "StarlampCards GPU Skija path unavailable; degrading to CPU raster"
                                + " fallback",
                        failure);
                releaseGpuResources();
                gpuFallback = true;
            }
            if (gpuPrepared) {
                if (!loggedGpuActive) {
                    LOGGER.info(
                            "StarlampCards Skija GPU hardware blitter active ({}x{}, shared GL"
                                    + " context, live glass backdrop {})",
                            safeW,
                            safeH,
                            backdropDisabled ? "fallback" : "enabled");
                    loggedGpuActive = true;
                }
                blitTextureQuad(gpuTexId, screenW, screenH, true);
                return;
            }
        }

        renderRasterFallbackAndBlit(safeW, safeH, virtualW, virtualH, screenW, screenH, painter);
    }

    private void ensureGlContextOnGameThread() {
        long currentCtx = GLFW.glfwGetCurrentContext();
        if (currentCtx == 0L) {
            throw new IllegalStateException("No current Minecraft OpenGL context");
        }
        if (glContext != null && glContext.gameWindow() != currentCtx) {
            releaseGpuResources();
        }
        if (glContext == null) {
            glContext = new StarlampGlContext(currentCtx);
        }
    }

    private void ensureDirectContextAndTargetInContext(int safeW, int safeH, int fbW, int fbH) {
        if (directContext == null) {
            directContext = DirectContext.makeGL();
            if (directContext == null) {
                throw new IllegalStateException("DirectContext.makeGL() returned null");
            }
            drainGlErrors();
        }
        ensureGpuTargetInContext(safeW, safeH, fbW, fbH);
    }

    private void ensureGpuTargetInContext(int w, int h, int fbW, int fbH) {
        if (gpuSurface != null
                && gpuW == w
                && gpuH == h
                && gpuTexId != 0
                && gpuFbo != 0
                && GL11.glIsTexture(gpuTexId)) {
            return;
        }
        releaseGpuTargetInContext();

        int filter = (w == fbW && h == fbH) ? GL11.GL_NEAREST : GL11.GL_LINEAR;
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int prevRbo = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
        try {
            gpuTexId = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, gpuTexId);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, 0);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
            GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    GL11.GL_RGBA8,
                    w,
                    h,
                    0,
                    GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE,
                    (ByteBuffer) null);

            gpuFbo = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, gpuFbo);
            GL30.glFramebufferTexture2D(
                    GL30.GL_FRAMEBUFFER,
                    GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D,
                    gpuTexId,
                    0);

            gpuStencilRbo = GL30.glGenRenderbuffers();
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, gpuStencilRbo);
            GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_STENCIL_INDEX8, w, h);
            GL30.glFramebufferRenderbuffer(
                    GL30.GL_FRAMEBUFFER,
                    GL30.GL_STENCIL_ATTACHMENT,
                    GL30.GL_RENDERBUFFER,
                    gpuStencilRbo);

            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException(
                        "Incomplete Starlamp GPU framebuffer: 0x" + Integer.toHexString(status));
            }

            backendTarget = BackendRenderTarget.makeGL(w, h, 0, 8, gpuFbo, GL11.GL_RGBA8);
            gpuSurface =
                    Surface.wrapBackendRenderTarget(
                            directContext,
                            backendTarget,
                            SurfaceOrigin.BOTTOM_LEFT,
                            ColorType.RGBA_8888,
                            ColorSpace.getSRGB());
            if (gpuSurface == null) {
                throw new IllegalStateException("Cannot wrap Starlamp GPU BackendRenderTarget");
            }
            gpuW = w;
            gpuH = h;
            checkGl("GPU target creation");
        } catch (Throwable failure) {
            releaseGpuTargetInContext();
            throw failure;
        } finally {
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, prevRbo);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
        }
    }

    private void ensureBackdropResourcesInContext(int blurW, int blurH) {
        if (backdropBlurSurface != null
                && backdropDownImage != null
                && backdropW == blurW
                && backdropH == blurH
                && backdropSrcFbo != 0
                && backdropDownFbo != 0
                && backdropDownTex != 0
                && GL11.glIsTexture(backdropDownTex)) {
            return;
        }
        releaseBackdropResourcesInContext();

        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        try {
            backdropDownTex = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, backdropDownTex);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, 0);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
            GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    GL11.GL_RGBA8,
                    blurW,
                    blurH,
                    0,
                    GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE,
                    (ByteBuffer) null);

            backdropSrcFbo = GL30.glGenFramebuffers();
            backdropDownFbo = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, backdropDownFbo);
            GL30.glFramebufferTexture2D(
                    GL30.GL_FRAMEBUFFER,
                    GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D,
                    backdropDownTex,
                    0);
            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException(
                        "Incomplete Starlamp backdrop FBO: 0x" + Integer.toHexString(status));
            }

            GLTextureInfo texInfo =
                    new GLTextureInfo(GL11.GL_TEXTURE_2D, backdropDownTex, GL11.GL_RGBA8);
            backdropDownBackendTex = BackendTexture.makeGL(blurW, blurH, false, texInfo);
            backdropDownImage =
                    Image.borrowTextureFrom(
                            directContext,
                            backdropDownBackendTex,
                            SurfaceOrigin.BOTTOM_LEFT,
                            ColorType.RGBA_8888,
                            ColorAlphaType.OPAQUE,
                            ColorSpace.getSRGB(),
                            null);

            ImageInfo blurInfo =
                    new ImageInfo(
                            blurW,
                            blurH,
                            ColorType.RGBA_8888,
                            ColorAlphaType.PREMUL,
                            ColorSpace.getSRGB());
            backdropBlurSurface = Surface.makeRenderTarget(directContext, true, blurInfo);
            if (backdropBlurSurface == null) {
                throw new IllegalStateException("Cannot allocate Starlamp GPU blur surface");
            }
            backdropBlurFilter =
                    ImageFilter.makeBlur(
                            QUARTER_BLUR_SIGMA, QUARTER_BLUR_SIGMA, FilterTileMode.CLAMP);
            backdropBlurPaint = new Paint();
            backdropBlurPaint.setImageFilter(backdropBlurFilter);

            backdropW = blurW;
            backdropH = blurH;
            checkGl("backdrop resource creation");
        } catch (Throwable failure) {
            releaseBackdropResourcesInContext();
            throw failure;
        } finally {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
        }
    }

    private Image captureBlurredBackdropInContext(
            int mcColorTex, int mcTargetW, int mcTargetH, int safeW, int safeH) {
        if (backdropDisabled
                || mcColorTex <= 0
                || mcTargetW <= 0
                || mcTargetH <= 0
                || !GL11.glIsTexture(mcColorTex)) {
            return null;
        }
        try {
            int blurW = Math.max(1, safeW / 4);
            int blurH = Math.max(1, safeH / 4);
            ensureBackdropResourcesInContext(blurW, blurH);

            int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            boolean prevScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            boolean blitted = false;
            try {
                if (prevScissor) {
                    GL11.glDisable(GL11.GL_SCISSOR_TEST);
                }
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, backdropSrcFbo);
                GL30.glFramebufferTexture2D(
                        GL30.GL_READ_FRAMEBUFFER,
                        GL30.GL_COLOR_ATTACHMENT0,
                        GL11.GL_TEXTURE_2D,
                        mcColorTex,
                        0);
                if (GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER)
                        == GL30.GL_FRAMEBUFFER_COMPLETE) {
                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, backdropDownFbo);
                    GL30.glBlitFramebuffer(
                            0,
                            0,
                            mcTargetW,
                            mcTargetH,
                            0,
                            0,
                            blurW,
                            blurH,
                            GL11.GL_COLOR_BUFFER_BIT,
                            GL11.GL_LINEAR);
                    blitted = true;
                }
            } finally {
                // Always detach MC's color texture immediately so we never retain it on our FBO
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, backdropSrcFbo);
                GL30.glFramebufferTexture2D(
                        GL30.GL_READ_FRAMEBUFFER,
                        GL30.GL_COLOR_ATTACHMENT0,
                        GL11.GL_TEXTURE_2D,
                        0,
                        0);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDrawFbo);
                if (prevScissor) {
                    GL11.glEnable(GL11.GL_SCISSOR_TEST);
                }
            }
            if (!blitted) {
                return null;
            }

            directContext.resetGLAll();
            Canvas bc = backdropBlurSurface.getCanvas();
            int bSave = bc.save();
            try {
                bc.resetMatrix();
                bc.drawImage(backdropDownImage, 0f, 0f, backdropBlurPaint);
            } finally {
                bc.restoreToCount(bSave);
            }
            return backdropBlurSurface.makeImageSnapshot();
        } catch (Throwable failure) {
            LOGGER.warn(
                    "StarlampCards live glass backdrop capture disabled; using frosted fallback",
                    failure);
            backdropDisabled = true;
            releaseBackdropResourcesInContext();
            drainGlErrors();
            return null;
        }
    }

    private void paintGpuSurfaceInContext(
            int safeW,
            int safeH,
            float virtualW,
            float virtualH,
            int mcColorTex,
            int mcTargetW,
            int mcTargetH,
            FramePainter painter) {
        Image blurredSnapshot =
                captureBlurredBackdropInContext(mcColorTex, mcTargetW, mcTargetH, safeW, safeH);
        if (blurredSnapshot != null) {
            glass.bindBackdrop(blurredSnapshot, safeW, safeH);
        } else {
            glass.clearBackdrop();
        }

        directContext.resetGLAll();
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, gpuFbo);
        GL11.glViewport(0, 0, safeW, safeH);

        Canvas c = gpuSurface.getCanvas();
        int save = c.save();
        try {
            c.resetMatrix();
            c.clear(0x00000000);
            c.scale(safeW / virtualW, safeH / virtualH);
            painter.paint(c, draw, glass);
        } finally {
            c.restoreToCount(save);
            glass.clearBackdrop();
            directContext.flushAndSubmit(gpuSurface);
            if (blurredSnapshot != null) {
                blurredSnapshot.close();
            }
        }
    }

    private void ensureRasterBuffers(int w, int h) {
        if (rasterSurface != null && rasterW == w && rasterH == h && rasterTexId != 0) {
            return;
        }
        releaseRasterSurface();

        rasterW = w;
        rasterH = h;
        pixelBuffer = MemoryUtil.memAlloc(Math.multiplyExact(Math.multiplyExact(w, h), 4));
        ImageInfo info =
                new ImageInfo(
                        w, h, ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.getSRGB());
        rasterSurface =
                Surface.makeRasterDirect(info, MemoryUtil.memAddress(pixelBuffer), (long) w * 4L);

        if (rasterTexId == 0) {
            rasterTexId = GL11.glGenTextures();
        }
        int prevUnpackBuf = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int prevAlign = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        int prevRowLen = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int prevSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int prevSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        try {
            RenderSystem.bindTexture(rasterTexId);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    GL11.GL_RGBA8,
                    w,
                    h,
                    0,
                    GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE,
                    (ByteBuffer) null);
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, prevUnpackBuf);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, prevAlign);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, prevRowLen);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, prevSkipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, prevSkipPixels);
        }
    }

    private void renderRasterFallbackAndBlit(
            int safeW,
            int safeH,
            float virtualW,
            float virtualH,
            int screenW,
            int screenH,
            FramePainter painter) {
        ensureRasterBuffers(safeW, safeH);
        glass.clearBackdrop();

        Canvas c = rasterSurface.getCanvas();
        int save = c.save();
        try {
            c.resetMatrix();
            c.clear(0x00000000);
            c.scale(safeW / virtualW, safeH / virtualH);
            painter.paint(c, draw, glass);
        } finally {
            c.restoreToCount(save);
        }

        int prevUnpackBuf = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int prevAlign = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        int prevRowLen = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int prevSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int prevSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        try {
            RenderSystem.bindTexture(rasterTexId);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
            pixelBuffer.position(0);
            GL11.glTexSubImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    0,
                    0,
                    safeW,
                    safeH,
                    GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE,
                    pixelBuffer);
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, prevUnpackBuf);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, prevAlign);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, prevRowLen);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, prevSkipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, prevSkipPixels);
        }

        blitTextureQuad(rasterTexId, screenW, screenH, false);
    }

    /**
     * Composites the rendered premultiplied-alpha texture across the Minecraft viewport using
     * Minecraft's own RenderSystem/GlStateManager so Iris/shaders and other mods stay consistent.
     */
    private static void blitTextureQuad(
            int textureId, int screenW, int screenH, boolean gpuBottomLeftOrigin) {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, textureId);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        try {
            float vTop = gpuBottomLeftOrigin ? 1f : 0f;
            float vBottom = gpuBottomLeftOrigin ? 0f : 1f;
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder bb = tess.getBuilder();
            bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            bb.vertex(0.0, screenH, 0.0).uv(0f, vBottom).endVertex();
            bb.vertex(screenW, screenH, 0.0).uv(1f, vBottom).endVertex();
            bb.vertex(screenW, 0.0, 0.0).uv(1f, vTop).endVertex();
            bb.vertex(0.0, 0.0, 0.0).uv(0f, vTop).endVertex();
            tess.end();
        } finally {
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.defaultBlendFunc();
        }
    }

    private void releaseBackdropResourcesInContext() {
        if (backdropBlurPaint != null) {
            backdropBlurPaint.close();
            backdropBlurPaint = null;
        }
        if (backdropBlurFilter != null) {
            backdropBlurFilter.close();
            backdropBlurFilter = null;
        }
        if (backdropBlurSurface != null) {
            backdropBlurSurface.close();
            backdropBlurSurface = null;
        }
        if (backdropDownImage != null) {
            backdropDownImage.close();
            backdropDownImage = null;
        }
        if (backdropDownBackendTex != null) {
            backdropDownBackendTex.close();
            backdropDownBackendTex = null;
        }
        if (backdropSrcFbo != 0) {
            GL30.glDeleteFramebuffers(backdropSrcFbo);
            backdropSrcFbo = 0;
        }
        if (backdropDownFbo != 0) {
            GL30.glDeleteFramebuffers(backdropDownFbo);
            backdropDownFbo = 0;
        }
        if (backdropDownTex != 0) {
            GL11.glDeleteTextures(backdropDownTex);
            backdropDownTex = 0;
        }
        backdropW = 0;
        backdropH = 0;
    }

    private void releaseBackdropJavaHandlesOnly() {
        if (backdropBlurPaint != null) {
            backdropBlurPaint.close();
            backdropBlurPaint = null;
        }
        if (backdropBlurFilter != null) {
            backdropBlurFilter.close();
            backdropBlurFilter = null;
        }
        if (backdropBlurSurface != null) {
            backdropBlurSurface.close();
            backdropBlurSurface = null;
        }
        if (backdropDownImage != null) {
            backdropDownImage.close();
            backdropDownImage = null;
        }
        if (backdropDownBackendTex != null) {
            backdropDownBackendTex.close();
            backdropDownBackendTex = null;
        }
        backdropSrcFbo = 0;
        backdropDownFbo = 0;
        backdropDownTex = 0;
        backdropW = 0;
        backdropH = 0;
    }

    private void releaseGpuTargetInContext() {
        if (draw != null) draw.dropFoldingPage();
        releaseBackdropResourcesInContext();
        if (gpuSurface != null) {
            gpuSurface.close();
            gpuSurface = null;
        }
        if (backendTarget != null) {
            backendTarget.close();
            backendTarget = null;
        }
        if (gpuFbo != 0) {
            GL30.glDeleteFramebuffers(gpuFbo);
            gpuFbo = 0;
        }
        if (gpuStencilRbo != 0) {
            GL30.glDeleteRenderbuffers(gpuStencilRbo);
            gpuStencilRbo = 0;
        }
        if (gpuTexId != 0) {
            GL11.glDeleteTextures(gpuTexId);
            gpuTexId = 0;
        }
        gpuW = 0;
        gpuH = 0;
    }

    private void releaseGpuResources() {
        if (glContext == null) {
            return;
        }
        boolean canEnter = GLFW.glfwGetCurrentContext() == glContext.gameWindow();
        if (canEnter) {
            try {
                glContext.enter();
                try {
                    if (directContext != null) {
                        directContext.resetGLAll();
                        directContext.flushAndSubmit(true);
                    }
                    releaseGpuTargetInContext();
                    if (directContext != null) {
                        directContext.close();
                        directContext = null;
                    }
                } finally {
                    glContext.leave();
                }
            } catch (Throwable failure) {
                LOGGER.warn("Error while releasing Starlamp GPU resources", failure);
            }
        } else {
            releaseBackdropJavaHandlesOnly();
            if (gpuSurface != null) {
                gpuSurface.close();
                gpuSurface = null;
            }
            if (backendTarget != null) {
                backendTarget.close();
                backendTarget = null;
            }
            if (directContext != null) {
                directContext.close();
                directContext = null;
            }
            gpuFbo = 0;
            gpuStencilRbo = 0;
            gpuTexId = 0;
            gpuW = 0;
            gpuH = 0;
        }
        try {
            glContext.close();
        } catch (Throwable failure) {
            LOGGER.warn("Error while closing Starlamp shared GL context", failure);
        } finally {
            glContext = null;
        }
    }

    private void releaseRasterSurface() {
        if (rasterSurface != null) {
            rasterSurface.close();
            rasterSurface = null;
        }
        if (pixelBuffer != null) {
            MemoryUtil.memFree(pixelBuffer);
            pixelBuffer = null;
        }
        rasterW = 0;
        rasterH = 0;
    }

    private static void drainGlErrors() {
        for (int i = 0; i < 8; i++) {
            if (GL11.glGetError() == GL11.GL_NO_ERROR) {
                return;
            }
        }
    }

    private static void checkGl(String stage) {
        int error = GL11.glGetError();
        if (error != GL11.GL_NO_ERROR) {
            throw new IllegalStateException(
                    "OpenGL error after Starlamp " + stage + ": 0x" + Integer.toHexString(error));
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        releaseGpuResources();
        releaseRasterSurface();
        if (glass != null) {
            glass.close();
            glass = null;
        }
        if (draw != null) {
            draw.close();
            draw = null;
        }
        if (rasterTexId != 0) {
            if (GLFW.glfwGetCurrentContext() != 0L) {
                GL11.glDeleteTextures(rasterTexId);
            }
            rasterTexId = 0;
        }
    }
}

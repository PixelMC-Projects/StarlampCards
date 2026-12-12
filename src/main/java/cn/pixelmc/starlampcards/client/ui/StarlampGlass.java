/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.ClipMode;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorSpace;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.FilterBlurMode;
import io.github.humbleui.skija.FilterTileMode;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageFilter;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.MaskFilter;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.PaintStrokeCap;
import io.github.humbleui.skija.PaintStrokeJoin;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.PathBuilder;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Shader;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;

import java.util.HashMap;
import java.util.Map;

/**
 * Clean-room Apache-2.0 HUB Winter Station frosted-glass, optional modal scene-blur, and
 * difference-clipped multi-layer shadow renderer for Starlamp Cards.
 *
 * <p>Works seamlessly in BOTH modes:
 *
 * <ul>
 *   <li><b>Live GPU mode</b> ({@link cn.pixelmc.starlampcards.client.StarlampSkijaBlitter}): binds
 *       a zero-copy 1/4-resolution Gaussian-blurred snapshot of Minecraft's live framebuffer per
 *       frame and samples it with CTM-independent device-pixel alignment (works cleanly inside
 *       scaled Lobby/Result folios as well as top-level HUD widgets).
 *   <li><b>Headless CPU / Fallback mode</b> ({@code NativeStarlampUiChecks} or CPU raster
 *       fallback): supports {@link #captureBackdropFromSurface(Surface)} / {@link
 *       #captureBackdropFromImage(Image, int, int)} for real offline optical blur, and gracefully
 *       degrades to calibrated higher-opacity layered frosted glass when no backdrop image is
 *       bound.
 * </ul>
 */
public final class StarlampGlass implements AutoCloseable {
    private static final float CPU_QUARTER_BLUR_SIGMA = 3.6f;

    /**
     * HUB Winter Station surface presets with calibrated live, fallback, hover, and press tokens.
     */
    public enum GlassPreset {
        FOLIO_SHELL(
                0xCC182633,
                0xD6121D28,
                0xF2182633,
                0xF5121D28,
                0x2CDCEBFF,
                0x2208101A,
                0x3CC4D7E8,
                true,
                true,
                ShadowTier.MODAL,
                StarlampDraw.INK_PRIMARY),
        SUB_CARD(
                0x5C25384B,
                0x6A1B2B3B,
                0x6E25384B,
                0x7A1B2B3B,
                0x22DCEBFF,
                0x1808101A,
                0x30B8CCE0,
                false,
                false,
                ShadowTier.SUB_CARD,
                StarlampDraw.INK_PRIMARY),
        SUB_CARD_GOLD(
                0x6C323029,
                0x7A222730,
                0x7E323029,
                0x8A222730,
                0x30EAD8A8,
                0x1C0A1018,
                0x60E4C98E,
                true,
                false,
                ShadowTier.SUB_CARD,
                StarlampDraw.INK_PRIMARY),
        SUB_CARD_RECESSED(
                0x5A0A131E,
                0x68070F18,
                0x6C0A131E,
                0x78070F18,
                0x00000000,
                0x00000000,
                0x2E9BB3C9,
                false,
                false,
                ShadowTier.RECESSED,
                StarlampDraw.INK_MUTED),
        HUD_PILL(
                0xA8182736,
                0xB8111D2A,
                0xDE182736,
                0xE6111D2A,
                0x2CE0EEFF,
                0x1E08101A,
                0x42BBD0E4,
                true,
                true,
                ShadowTier.HUD_FLOAT,
                StarlampDraw.INK_PRIMARY),
        HUD_DRAWER(
                0xAE172636,
                0xBE101C29,
                0xE0172636,
                0xE8101C29,
                0x2CDCEBFF,
                0x2008101A,
                0x3EC4D7E8,
                true,
                true,
                ShadowTier.HUD_FLOAT,
                StarlampDraw.INK_PRIMARY),
        TOAST_CARD(
                0xB8192837,
                0xC4121E2C,
                0xE6192837,
                0xEC121E2C,
                0x28DCEBFF,
                0x1E08101A,
                0x36BFD3E6,
                true,
                true,
                ShadowTier.HUD_FLOAT,
                StarlampDraw.INK_PRIMARY),
        SPEECH_BUBBLE(
                0xE8F6F1E6,
                0xE4EBE2D0,
                0xF5F6F1E6,
                0xF2EBE2D0,
                0x80FFFFFF,
                0x185A4B35,
                0x88C8B898,
                false,
                true,
                ShadowTier.SPEECH,
                StarlampDraw.INK_ON_PARCHMENT),
        BUTTON_PRIMARY(
                0xFFF4E7C8,
                0xFFE4CF9E,
                0xFFF4E7C8,
                0xFFE4CF9E,
                0x99FFFFFF,
                0x248A6E3B,
                0xCCF7E8C4,
                false,
                false,
                ShadowTier.BUTTON_GOLD,
                StarlampDraw.INK_ON_GOLD),
        BUTTON_SECONDARY(
                0x68263A4E,
                0x781C2D3E,
                0x7C263A4E,
                0x8C1C2D3E,
                0x28DCEBFF,
                0x1A08101A,
                0x4AA8C0D6,
                false,
                false,
                ShadowTier.BUTTON_SOFT,
                StarlampDraw.INK_PRIMARY),
        BUTTON_DANGER(
                0x44B85A56,
                0x4EA84E4A,
                0x58B85A56,
                0x62A84E4A,
                0x26FFD4D0,
                0x18180808,
                0x6EDC8E88,
                false,
                false,
                ShadowTier.BUTTON_SOFT,
                0xFFF0C6C2),
        BUTTON_DISABLED(
                0x4C162230,
                0x56111B27,
                0x5E162230,
                0x68111B27,
                0x10DCEBFF,
                0x00000000,
                0x2A7A90A6,
                false,
                false,
                ShadowTier.NONE,
                0xFF7B8FA4);

        final int liveTop;
        final int liveBottom;
        final int fallbackTop;
        final int fallbackBottom;
        final int topSpecular;
        final int bottomShade;
        final int borderColor;
        final boolean diagonalSheen;
        final boolean samplesBackdrop;
        final ShadowTier shadowTier;
        final int defaultInk;

        GlassPreset(
                int liveTop,
                int liveBottom,
                int fallbackTop,
                int fallbackBottom,
                int topSpecular,
                int bottomShade,
                int borderColor,
                boolean diagonalSheen,
                boolean samplesBackdrop,
                ShadowTier shadowTier,
                int defaultInk) {
            this.liveTop = liveTop;
            this.liveBottom = liveBottom;
            this.fallbackTop = fallbackTop;
            this.fallbackBottom = fallbackBottom;
            this.topSpecular = topSpecular;
            this.bottomShade = bottomShade;
            this.borderColor = borderColor;
            this.diagonalSheen = diagonalSheen;
            this.samplesBackdrop = samplesBackdrop;
            this.shadowTier = shadowTier;
            this.defaultInk = defaultInk;
        }

        /**
         * Whether this surface sits directly over the 3D scene and samples the blurred backdrop.
         */
        public boolean samplesBackdrop() {
            return samplesBackdrop;
        }

        /** Recommended HUB text ink color for this preset, optionally responding to hover. */
        public int inkColor(float hoverT) {
            float h = clamp01(hoverT);
            if (this == BUTTON_DANGER) {
                return StarlampDraw.lerpColor(defaultInk, 0xFFFFFFFF, h);
            }
            return defaultInk;
        }
    }

    private enum ShadowTier {
        NONE,
        RECESSED,
        SUB_CARD,
        BUTTON_SOFT,
        BUTTON_GOLD,
        SPEECH,
        HUD_FLOAT,
        MODAL
    }

    private final Paint paint = new Paint();
    private final Map<Integer, MaskFilter> blurFilterCache = new HashMap<>();

    // Non-owning per-frame backdrop reference (or pointing to ownedCpuBackdrop in headless checks)
    private Image backdropImage;
    private float backdropDeviceW;
    private float backdropDeviceH;

    // Optional owned CPU-blurred backdrop created by captureBackdropFromImage/Surface
    private Image ownedCpuBackdrop;

    /**
     * Binds a pre-blurred backdrop image for the current frame (non-owning; caller retains
     * ownership and closes it after flush).
     */
    public void bindBackdrop(Image blurredBackdrop, float deviceW, float deviceH) {
        if (blurredBackdrop == null || deviceW <= 0f || deviceH <= 0f) {
            clearBackdrop();
            return;
        }
        this.backdropImage = blurredBackdrop;
        this.backdropDeviceW = deviceW;
        this.backdropDeviceH = deviceH;
    }

    /** Clears the active backdrop binding without closing a caller-owned image. */
    public void clearBackdrop() {
        this.backdropImage = null;
        this.backdropDeviceW = 0f;
        this.backdropDeviceH = 0f;
    }

    /** Returns true when a live GPU or captured headless CPU blurred backdrop is bound. */
    public boolean hasLiveBackdrop() {
        return backdropImage != null && backdropDeviceW > 0f && backdropDeviceH > 0f;
    }

    /**
     * Headless CPU convenience helper (for {@code NativeStarlampUiChecks}): downsamples and blurs
     * {@code rawScene} to 1/4 resolution on CPU and binds it so offline previews match live GPU
     * frosted glass.
     */
    public void captureBackdropFromImage(Image rawScene, int deviceW, int deviceH) {
        releaseOwnedBackdrop();
        if (rawScene == null || deviceW <= 0 || deviceH <= 0) {
            return;
        }
        int blurW = Math.max(1, deviceW / 4);
        int blurH = Math.max(1, deviceH / 4);
        ImageInfo info =
                new ImageInfo(
                        blurW,
                        blurH,
                        ColorType.RGBA_8888,
                        ColorAlphaType.PREMUL,
                        ColorSpace.getSRGB());
        try (Surface downSurf = Surface.makeRaster(info);
                Surface blurSurf = Surface.makeRaster(info);
                ImageFilter blurFilter =
                        ImageFilter.makeBlur(
                                CPU_QUARTER_BLUR_SIGMA,
                                CPU_QUARTER_BLUR_SIGMA,
                                FilterTileMode.CLAMP);
                Paint blurPaint = new Paint()) {
            // 1. Downsample scene to 1/4 resolution
            Canvas dc = downSurf.getCanvas();
            dc.drawImageRect(
                    rawScene,
                    Rect.makeXYWH(0f, 0f, rawScene.getWidth(), rawScene.getHeight()),
                    Rect.makeXYWH(0f, 0f, blurW, blurH),
                    SamplingMode.LINEAR,
                    null,
                    false);
            try (Image downImg = downSurf.makeImageSnapshot()) {
                // 2. Gaussian blur at 1/4 resolution with CLAMP edge mode
                blurPaint.setImageFilter(blurFilter);
                Canvas bc = blurSurf.getCanvas();
                bc.drawImage(downImg, 0f, 0f, blurPaint);
                blurPaint.setImageFilter(null);
                ownedCpuBackdrop = blurSurf.makeImageSnapshot();
            }
            bindBackdrop(ownedCpuBackdrop, deviceW, deviceH);
        }
    }

    /**
     * Headless CPU convenience helper: captures the current contents of a raster {@link Surface}
     * (after drawing the tabletop background) into a 1/4-res blurred backdrop and binds it.
     */
    public void captureBackdropFromSurface(Surface rasterSurface) {
        if (rasterSurface == null) {
            releaseOwnedBackdrop();
            return;
        }
        try (Image raw = rasterSurface.makeImageSnapshot()) {
            captureBackdropFromImage(raw, rasterSurface.getWidth(), rasterSurface.getHeight());
        }
    }

    /** Releases any CPU-blurred backdrop created by {@link #captureBackdropFromImage}. */
    public void releaseOwnedBackdrop() {
        if (ownedCpuBackdrop != null) {
            if (backdropImage == ownedCpuBackdrop) {
                clearBackdrop();
            }
            ownedCpuBackdrop.close();
            ownedCpuBackdrop = null;
        }
    }

    // =========================================================================
    // Modal Scene Blur Backdrop (LOBBY & FINISHED ONLY — NEVER DURING GAMEPLAY!)
    // =========================================================================

    /**
     * Draws a gentle HUB Winter Station blurred scene backdrop and subtle winter pine-slate veil.
     *
     * <p><b>HARD RULE</b>: Call ONLY for {@code LOBBY} and {@code FINISHED} modal screens — NEVER
     * during active gameplay ({@code PLAYING_TURN}, {@code ACTION_BUFFER}, {@code CHOOSING_COLOR},
     * {@code WHEEL_SPIN}, {@code STARTIDE_SPIN}).
     *
     * @param blurAlpha opacity of the blurred backdrop in {@code [0, 1]} (e.g. {@code scrimAlpha})
     * @param dimAlpha opacity of the winter slate veil {@code #142428} in {@code [0, 1]} (e.g.
     *     {@code 0.29f * scrimAlpha} for exact HUB {@code 0x4A142428})
     */
    public void drawSceneBlurBackdrop(Canvas c, float w, float h, float blurAlpha, float dimAlpha) {
        float bAlpha = clamp01(blurAlpha);
        float dAlpha = clamp01(dimAlpha);
        if (bAlpha <= 0.001f && dAlpha <= 0.001f) {
            return;
        }
        if (hasLiveBackdrop()) {
            c.save();
            c.resetMatrix();
            try {
                if (bAlpha > 0.001f) {
                    drawBackdropImageDeviceAligned(c, bAlpha);
                }
                if (dAlpha > 0.001f) {
                    c.drawRect(
                            Rect.makeXYWH(0f, 0f, backdropDeviceW, backdropDeviceH),
                            solidFill(StarlampDraw.withAlpha(0xFF142428, dAlpha)));
                }
            } finally {
                c.restore();
            }
            return;
        }
        if (dAlpha > 0.001f && w > 0f && h > 0f) {
            c.drawRect(
                    Rect.makeXYWH(0f, 0f, w, h),
                    solidFill(StarlampDraw.withAlpha(0xFF142428, dAlpha)));
        }
    }

    /** Convenience modal backdrop using HUB's exact {@code 0x4A142428} winter pine-slate veil. */
    public void drawModalBackdrop(Canvas c, float w, float h, float progress01) {
        float p = clamp01(progress01);
        drawSceneBlurBackdrop(c, w, h, p * 0.92f, p * 0.29f);
    }

    // =========================================================================
    // Frosted Glass Surfaces & Circles
    // =========================================================================

    public void drawFrostedSurface(
            Canvas c, float x, float y, float w, float h, float r, GlassPreset preset) {
        drawFrostedSurface(c, x, y, w, h, r, preset, 0f, 0f, 0);
    }

    public void drawFrostedSurface(
            Canvas c,
            float x,
            float y,
            float w,
            float h,
            float r,
            GlassPreset preset,
            float hoverT,
            float pressT) {
        drawFrostedSurface(c, x, y, w, h, r, preset, hoverT, pressT, 0);
    }

    /**
     * Renders a HUB Winter Station frosted-glass rounded rectangle with:
     *
     * <ol>
     *   <li>Difference-clipped 2-layer soft outer drop shadow (never bleeds into translucent glass)
     *   <li>Live device-aligned blurred backdrop sample (or calibrated opaque-frost fallback)
     *   <li>Frost vertical tint gradient + optional 135-degree subtle inner sheen
     *   <li>Curved 1px top-edge specular catchlight + bottom inner grounding shade
     *   <li>Crisp 1px outer hairline border (with optional state override)
     * </ol>
     */
    public void drawFrostedSurface(
            Canvas c,
            float x,
            float y,
            float w,
            float h,
            float r,
            GlassPreset preset,
            float hoverT,
            float pressT,
            int borderOverrideArgb) {
        if (w <= 0.5f || h <= 0.5f || preset == null) {
            return;
        }
        float rad = Math.max(0f, Math.min(r, Math.min(w, h) * 0.5f));
        float hov = clamp01(hoverT);
        float prs = clamp01(pressT);
        RRect shape = RRect.makeXYWH(x, y, w, h, rad);

        // 1. Soft outer drop shadow (clipped OUT of the glass interior!)
        drawRRectShadows(c, x, y, w, h, rad, shape, preset.shadowTier, hov);

        // 2. Clipped glass interior: backdrop blur (top-level only) + frost tint + sheen + rim
        c.save();
        c.clipRRect(shape, true);
        try {
            boolean live = hasLiveBackdrop();
            if (live && preset.samplesBackdrop) {
                c.save();
                c.resetMatrix();
                try {
                    drawBackdropImageDeviceAligned(c, 1f);
                } finally {
                    c.restore();
                }
            }

            int[] fillColors = resolveFillGradient(preset, live, hov, prs);
            fillLinearInClip(c, x, y, x, y + h, fillColors, new float[] {0f, 1f}, x, y, w, h);

            if (preset.diagonalSheen) {
                int topCool = (preset == GlassPreset.SUB_CARD_GOLD) ? 0x12F5E2B6 : 0x0FDCEBFF;
                fillLinearInClip(
                        c,
                        x,
                        y,
                        x + w,
                        y + h,
                        new int[] {topCool, 0x00DCEBFF, 0x06E4C98E},
                        new float[] {0f, 0.52f, 1f},
                        x,
                        y,
                        w,
                        h);
            }

            if (preset.shadowTier == ShadowTier.RECESSED) {
                // Gentle recessed inner top shadow for empty seat cavities
                float recessH = Math.min(14f, h * 0.30f);
                fillLinearInClip(
                        c,
                        x,
                        y,
                        x,
                        y + recessH,
                        new int[] {0x2C040A12, 0x00040A12},
                        new float[] {0f, 1f},
                        x,
                        y,
                        w,
                        recessH);
            }

            // Smooth curved 1px top specular catchlight + bottom grounding shade
            drawInsetSpecularRim(c, x, y, w, h, rad, preset, hov);
        } finally {
            c.restore();
        }

        // 3. Crisp outer 1px hairline border
        int border = resolveBorderColor(preset, hov, prs, borderOverrideArgb);
        if ((border >>> 24) > 0) {
            RRect strokeShape =
                    RRect.makeXYWH(
                            x + 0.5f,
                            y + 0.5f,
                            Math.max(0.5f, w - 1.0f),
                            Math.max(0.5f, h - 1.0f),
                            Math.max(0f, rad - 0.5f));
            c.drawRRect(strokeShape, strokePaint(border, 1.0f));
        }
    }

    /**
     * Renders a HUB frosted-glass circle (ideal for Turn Compass, close buttons, and dial bases).
     */
    public void drawFrostedCircle(Canvas c, float cx, float cy, float radius, GlassPreset preset) {
        drawFrostedCircle(c, cx, cy, radius, preset, 0f, 0f, 0);
    }

    /**
     * Renders a HUB frosted-glass circle with optional hover/press modulation and outer rim color
     * override.
     */
    public void drawFrostedCircle(
            Canvas c,
            float cx,
            float cy,
            float radius,
            GlassPreset preset,
            float hoverT,
            float pressT,
            int borderOverrideArgb) {
        if (radius <= 0.5f || preset == null) {
            return;
        }
        float d = radius * 2f;
        drawFrostedSurface(
                c,
                cx - radius,
                cy - radius,
                d,
                d,
                radius,
                preset,
                hoverT,
                pressT,
                borderOverrideArgb);
    }

    /**
     * Renders a HUB notification toast card ({@link GlassPreset#TOAST_CARD}) with a cleanly clipped
     * 3px left accent spine.
     */
    public void drawToastSurface(
            Canvas c, float x, float y, float w, float h, float r, int accentSpineColor) {
        drawFrostedSurface(c, x, y, w, h, r, GlassPreset.TOAST_CARD);
        if ((accentSpineColor >>> 24) > 0 && w > 4f && h > 4f) {
            float rad = Math.max(0f, Math.min(r, Math.min(w, h) * 0.5f));
            c.save();
            c.clipRRect(RRect.makeXYWH(x, y, w, h, rad), true);
            c.drawRect(Rect.makeXYWH(x, y, 3.0f, h), solidFill(accentSpineColor));
            c.restore();
        }
    }

    /**
     * Renders a warm-frosted parchment speech bubble ({@link GlassPreset#SPEECH_BUBBLE}) with a
     * subtle integrated pointer tail and soft outer shadow.
     */
    public void drawSpeechBubble(
            Canvas c,
            float x,
            float y,
            float w,
            float h,
            float r,
            float tailAnchorX,
            boolean tailOnBottom) {
        if (w <= 4f || h <= 4f) {
            return;
        }
        float rad = Math.max(2f, Math.min(r, Math.min(w, h) * 0.5f));
        float tailH = 6.0f;
        float tailHalfW = 5.5f;
        float clampedAnchor =
                Math.max(x + rad + tailHalfW, Math.min(x + w - rad - tailHalfW, tailAnchorX));

        try (Path bubblePath =
                buildSpeechBubblePath(
                        x, y, w, h, rad, clampedAnchor, tailHalfW, tailH, tailOnBottom)) {
            // Difference-clipped shadow
            c.save();
            c.clipPath(bubblePath, ClipMode.DIFFERENCE, true);
            drawPathShadow(c, bubblePath, 0f, 6f, 11f, 0x48040A14);
            drawPathShadow(c, bubblePath, 0f, 2f, 4f, 0x2A060E1C);
            c.restore();

            // Clipped frosted backdrop + warm parchment tint
            c.save();
            c.clipPath(bubblePath, true);
            try {
                boolean live = hasLiveBackdrop();
                if (live) {
                    c.save();
                    c.resetMatrix();
                    try {
                        drawBackdropImageDeviceAligned(c, 1f);
                    } finally {
                        c.restore();
                    }
                }
                int topCol =
                        live
                                ? GlassPreset.SPEECH_BUBBLE.liveTop
                                : GlassPreset.SPEECH_BUBBLE.fallbackTop;
                int botCol =
                        live
                                ? GlassPreset.SPEECH_BUBBLE.liveBottom
                                : GlassPreset.SPEECH_BUBBLE.fallbackBottom;
                float fullTop = tailOnBottom ? y : (y - tailH);
                float fullH = h + tailH;
                fillLinearInClip(
                        c,
                        x,
                        fullTop,
                        x,
                        fullTop + fullH,
                        new int[] {topCol, botCol},
                        new float[] {0f, 1f},
                        x - 1f,
                        fullTop - 1f,
                        w + 2f,
                        fullH + 2f);
                // Crisp top inner catchlight inside bubble body
                try (Shader specShader =
                        Shader.makeLinearGradient(
                                x,
                                y,
                                x,
                                y + Math.min(h * 0.45f, 14f),
                                new int[] {GlassPreset.SPEECH_BUBBLE.topSpecular, 0x00FFFFFF},
                                new float[] {0f, 1f})) {
                    Paint sp = strokePaint(0xFFFFFFFF, 1.0f);
                    sp.setShader(specShader);
                    c.drawPath(bubblePath, sp);
                    sp.setShader(null);
                }
            } finally {
                c.restore();
            }

            // Outer refined border
            c.drawPath(bubblePath, strokePaint(GlassPreset.SPEECH_BUBBLE.borderColor, 1.0f));
        }
    }

    // =========================================================================
    // Internal Glass & Shadow Primitives
    // =========================================================================

    private void drawBackdropImageDeviceAligned(Canvas c, float alpha01) {
        if (backdropImage == null) {
            return;
        }
        paint.reset();
        paint.setAntiAlias(true);
        paint.setAlpha(Math.max(0, Math.min(255, Math.round(alpha01 * 255f))));
        c.drawImageRect(
                backdropImage,
                Rect.makeXYWH(0f, 0f, backdropImage.getWidth(), backdropImage.getHeight()),
                Rect.makeXYWH(0f, 0f, backdropDeviceW, backdropDeviceH),
                SamplingMode.LINEAR,
                paint,
                false);
    }

    private void drawRRectShadows(
            Canvas c,
            float x,
            float y,
            float w,
            float h,
            float rad,
            RRect outerShape,
            ShadowTier tier,
            float hoverT) {
        if (tier == ShadowTier.NONE || tier == ShadowTier.RECESSED) {
            return;
        }
        c.save();
        c.clipRRect(outerShape, ClipMode.DIFFERENCE, true);
        try {
            switch (tier) {
                case MODAL -> {
                    drawBlurredRRect(c, x, y, w, h, rad, 22f, 28f, -10f, 0x7A040A14);
                    drawBlurredRRect(c, x, y, w, h, rad, 5f, 9f, -4f, 0x48060E1C);
                }
                case HUD_FLOAT -> {
                    drawBlurredRRect(c, x, y, w, h, rad, 10f, 16f, -4f, 0x5C040A14);
                    drawBlurredRRect(c, x, y, w, h, rad, 3f, 5f, -2f, 0x38060E1C);
                }
                case SPEECH -> {
                    drawBlurredRRect(c, x, y, w, h, rad, 6f, 11f, -2f, 0x48040A14);
                    drawBlurredRRect(c, x, y, w, h, rad, 2f, 4f, -1f, 0x2A060E1C);
                }
                case SUB_CARD -> drawBlurredRRect(c, x, y, w, h, rad, 3f, 7f, -2f, 0x28050B14);
                case BUTTON_SOFT -> drawBlurredRRect(c, x, y, w, h, rad, 2f, 4.5f, -1f, 0x28050B14);
                case BUTTON_GOLD -> {
                    drawBlurredRRect(c, x, y, w, h, rad, 2.5f, 5f, -1f, 0x32050B14);
                    if (hoverT > 0.01f) {
                        drawBlurredRRect(
                                c,
                                x,
                                y,
                                w,
                                h,
                                rad,
                                4f,
                                12f,
                                0f,
                                StarlampDraw.multiplyAlpha(0x24E4C98E, hoverT));
                    }
                }
                default -> {}
            }
        } finally {
            c.restore();
        }
    }

    private void drawBlurredRRect(
            Canvas c,
            float x,
            float y,
            float w,
            float h,
            float rad,
            float dy,
            float sigma,
            float spread,
            int color) {
        if ((color >>> 24) == 0 || sigma <= 0.1f) {
            return;
        }
        float sx = x - spread;
        float sy = y - spread + dy;
        float sw = w + spread * 2f;
        float sh = h + spread * 2f;
        if (sw < 2f) {
            sx = x + w * 0.5f - 1f;
            sw = 2f;
        }
        if (sh < 2f) {
            sy = y + h * 0.5f + dy - 1f;
            sh = 2f;
        }
        float sr = Math.max(0f, Math.min(rad + spread, Math.min(sw, sh) * 0.5f));
        Paint p = solidFill(color);
        p.setMaskFilter(cachedBlurMask(sigma));
        c.drawRRect(RRect.makeXYWH(sx, sy, sw, sh, sr), p);
        p.setMaskFilter(null);
    }

    private void drawPathShadow(Canvas c, Path path, float dx, float dy, float sigma, int color) {
        if ((color >>> 24) == 0 || sigma <= 0.1f) {
            return;
        }
        c.save();
        c.translate(dx, dy);
        Paint p = solidFill(color);
        p.setMaskFilter(cachedBlurMask(sigma));
        c.drawPath(path, p);
        p.setMaskFilter(null);
        c.restore();
    }

    private void drawInsetSpecularRim(
            Canvas c,
            float x,
            float y,
            float w,
            float h,
            float rad,
            GlassPreset preset,
            float hoverT) {
        int topSpec = preset.topSpecular;
        int botShade = preset.bottomShade;
        if ((topSpec >>> 24) == 0 && (botShade >>> 24) == 0) {
            return;
        }
        if (hoverT > 0.01f && (topSpec >>> 24) > 0) {
            topSpec =
                    StarlampDraw.lerpColor(
                            topSpec, StarlampDraw.withAlpha(topSpec, 0.45f), hoverT * 0.35f);
        }
        float inset = 1.0f;
        float iw = Math.max(1f, w - inset * 2f);
        float ih = Math.max(1f, h - inset * 2f);
        float ir = Math.max(0f, Math.min(rad - inset, Math.min(iw, ih) * 0.5f));
        RRect inner = RRect.makeXYWH(x + inset, y + inset, iw, ih, ir);

        float topStop =
                Math.min(0.45f, Math.max(0.18f, (Math.max(14f, rad * 1.3f)) / Math.max(1f, h)));
        float botStop = Math.max(topStop + 0.05f, 0.78f);
        try (Shader shader =
                Shader.makeLinearGradient(
                        x,
                        y + inset,
                        x,
                        y + h - inset,
                        new int[] {topSpec, 0x00FFFFFF, 0x00000000, botShade},
                        new float[] {0f, topStop, botStop, 1f})) {
            Paint sp = strokePaint(0xFFFFFFFF, 1.0f);
            sp.setShader(shader);
            c.drawRRect(inner, sp);
            sp.setShader(null);
        }
    }

    private void fillLinearInClip(
            Canvas c,
            float x0,
            float y0,
            float x1,
            float y1,
            int[] colors,
            float[] stops,
            float rx,
            float ry,
            float rw,
            float rh) {
        try (Shader shader = Shader.makeLinearGradient(x0, y0, x1, y1, colors, stops)) {
            Paint p = solidFill(0xFFFFFFFF);
            p.setShader(shader);
            c.drawRect(Rect.makeXYWH(rx, ry, rw, rh), p);
            p.setShader(null);
        }
    }

    private static int[] resolveFillGradient(
            GlassPreset preset, boolean live, float hoverT, float pressT) {
        int top = live ? preset.liveTop : preset.fallbackTop;
        int bot = live ? preset.liveBottom : preset.fallbackBottom;

        switch (preset) {
            case BUTTON_PRIMARY -> {
                if (hoverT > 0.001f) {
                    top = StarlampDraw.lerpColor(top, 0xFFFFF3D8, hoverT);
                    bot = StarlampDraw.lerpColor(bot, 0xFFEEDB9F, hoverT);
                }
                if (pressT > 0.001f) {
                    top = StarlampDraw.lerpColor(top, 0xFFE5D2A4, pressT);
                    bot = StarlampDraw.lerpColor(bot, 0xFFD4BC86, pressT);
                }
            }
            case BUTTON_SECONDARY -> {
                int hovTop = live ? 0x94324B64 : 0xA8324B64;
                int hovBot = live ? 0xA2253A50 : 0xB6253A50;
                int prsTop = live ? 0x801A2838 : 0x941A2838;
                int prsBot = live ? 0x8E14212F : 0xA214212F;
                if (hoverT > 0.001f) {
                    top = StarlampDraw.lerpColor(top, hovTop, hoverT);
                    bot = StarlampDraw.lerpColor(bot, hovBot, hoverT);
                }
                if (pressT > 0.001f) {
                    top = StarlampDraw.lerpColor(top, prsTop, pressT);
                    bot = StarlampDraw.lerpColor(bot, prsBot, pressT);
                }
            }
            case BUTTON_DANGER -> {
                int hovCol = live ? 0x72CC6660 : 0x88CC6660;
                int prsCol = live ? 0x5EA84E4A : 0x74A84E4A;
                if (hoverT > 0.001f) {
                    top = StarlampDraw.lerpColor(top, hovCol, hoverT);
                    bot = StarlampDraw.lerpColor(bot, hovCol, hoverT);
                }
                if (pressT > 0.001f) {
                    top = StarlampDraw.lerpColor(top, prsCol, pressT);
                    bot = StarlampDraw.lerpColor(bot, prsCol, pressT);
                }
            }
            case HUD_PILL, HUD_DRAWER -> {
                if (hoverT > 0.001f) {
                    top = StarlampDraw.lerpColor(top, 0xCC24384C, hoverT * 0.45f);
                    bot = StarlampDraw.lerpColor(bot, 0xD61B2C3E, hoverT * 0.45f);
                }
            }
            case SUB_CARD -> {
                if (hoverT > 0.001f) {
                    top = StarlampDraw.lerpColor(top, 0x802D445C, hoverT * 0.55f);
                    bot = StarlampDraw.lerpColor(bot, 0x8E23364A, hoverT * 0.55f);
                }
            }
            default -> {}
        }
        return new int[] {top, bot};
    }

    private static int resolveBorderColor(
            GlassPreset preset, float hoverT, float pressT, int borderOverrideArgb) {
        if (borderOverrideArgb != 0) {
            return borderOverrideArgb;
        }
        int base = preset.borderColor;
        return switch (preset) {
            case BUTTON_SECONDARY ->
                    hoverT > 0.001f ? StarlampDraw.lerpColor(base, 0x7CC8DDF0, hoverT) : base;
            case BUTTON_DANGER ->
                    hoverT > 0.001f ? StarlampDraw.lerpColor(base, 0xB8F0A8A2, hoverT) : base;
            case BUTTON_PRIMARY ->
                    pressT > 0.001f ? StarlampDraw.lerpColor(base, 0xB8D8BD85, pressT) : base;
            case HUD_PILL, HUD_DRAWER ->
                    hoverT > 0.001f
                            ? StarlampDraw.lerpColor(base, 0x7AE4C98E, hoverT * 0.65f)
                            : base;
            default -> base;
        };
    }

    private static Path buildSpeechBubblePath(
            float x,
            float y,
            float w,
            float h,
            float r,
            float tailX,
            float tailHalfW,
            float tailH,
            boolean tailOnBottom) {
        try (PathBuilder pb = new PathBuilder()) {
            // Top-left corner start
            pb.moveTo(x + r, y);
            if (!tailOnBottom) {
                pb.lineTo(tailX - tailHalfW, y);
                pb.lineTo(tailX, y - tailH);
                pb.lineTo(tailX + tailHalfW, y);
            }
            pb.lineTo(x + w - r, y);
            pb.quadTo(x + w, y, x + w, y + r);
            pb.lineTo(x + w, y + h - r);
            pb.quadTo(x + w, y + h, x + w - r, y + h);
            if (tailOnBottom) {
                pb.lineTo(tailX + tailHalfW, y + h);
                pb.lineTo(tailX, y + h + tailH);
                pb.lineTo(tailX - tailHalfW, y + h);
            }
            pb.lineTo(x + r, y + h);
            pb.quadTo(x, y + h, x, y + h - r);
            pb.lineTo(x, y + r);
            pb.quadTo(x, y, x + r, y);
            pb.closePath();
            return pb.build();
        }
    }

    private MaskFilter cachedBlurMask(float sigma) {
        int key = Math.max(1, Math.round(sigma * 2f));
        return blurFilterCache.computeIfAbsent(
                key, k -> MaskFilter.makeBlur(FilterBlurMode.NORMAL, k * 0.5f));
    }

    private Paint solidFill(int color) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setMode(PaintMode.FILL);
        paint.setColor(color);
        return paint;
    }

    private Paint strokePaint(int color, float width) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setMode(PaintMode.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(PaintStrokeCap.ROUND);
        paint.setStrokeJoin(PaintStrokeJoin.ROUND);
        paint.setColor(color);
        return paint;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    @Override
    public void close() {
        clearBackdrop();
        releaseOwnedBackdrop();
        for (MaskFilter mf : blurFilterCache.values()) {
            mf.close();
        }
        blurFilterCache.clear();
        paint.close();
    }
}

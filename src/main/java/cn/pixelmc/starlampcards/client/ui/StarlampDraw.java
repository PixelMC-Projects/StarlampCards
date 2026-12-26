/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import io.github.humbleui.skija.*;
import io.github.humbleui.skija.shaper.Shaper;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;

import java.util.HashMap;
import java.util.Map;

/**
 * Lightweight, zero-bloat Skija drawing, HUB Winter Station token palette, crisp vector micro-icon,
 * and CJK typography helper for Starlamp Cards (Apache-2.0 clean-room).
 */
public final class StarlampDraw implements AutoCloseable {
    // =========================================================================
    // HUB Winter Station (旅人手册·冬日驿站) Color Tokens
    // =========================================================================

    // Four-tier ink hierarchy (warm station paper-lamp ink on frosted slate glass)
    public static final int INK_PRIMARY = 0xFFF2EDE0;
    public static final int INK_SECONDARY = 0xFFC3D0DE;
    public static final int INK_MUTED = 0xFF8C9FB4;
    public static final int INK_SUBTLE = 0xFF64778C;
    public static final int INK_ON_GOLD = 0xFF1A2830;
    public static final int INK_ON_PARCHMENT = 0xFF22303A;

    // Restrained accents (champagne gold, winter pine jade, ice mist blue, soft coral)
    public static final int ACCENT_GOLD = 0xFFE4C98E;
    public static final int ACCENT_GOLD_DIM = 0xFFB89E6B;
    public static final int ACCENT_GOLD_ACTIVE = 0xFFF3D78C;
    public static final int ACCENT_JADE = 0xFF9AC7AC;
    public static final int ACCENT_ICE = 0xFF8EC5E0;
    public static final int ACCENT_CORAL = 0xFFDF928B;
    public static final int ACCENT_CORAL_ALERT = 0xFFD4635C;

    // Modal veil & hairline dividers
    public static final int SCRIM_WINTER = 0x4A142428;
    public static final int HAIRLINE_DIVIDER = 0x26C4D7E8;
    public static final int HAIRLINE_GOLD = 0x4CE4C98E;

    // =========================================================================
    // HUB Concentric Corner Radius System
    // =========================================================================

    public static final float R_FOLIO_SHELL = 20f;
    public static final float R_DRAWER = 14f;
    public static final float R_TOAST = 14f;
    public static final float R_SUB_CARD = 12f;
    public static final float R_SPEECH = 12f;
    public static final float R_CHAMPION_AVATAR = 12f;
    public static final float R_TRIGGER_SQ = 11f;
    public static final float R_BUTTON = 9f;
    public static final float R_AVATAR = 8f;
    public static final float R_TAG = 6f;

    public static float pillRadius(float height) {
        return Math.max(0f, height * 0.5f);
    }

    private static final String[] UI_FAMILIES = {
        "Microsoft YaHei UI", "Microsoft YaHei", "Segoe UI", "PingFang SC", "sans-serif"
    };
    private static final String[] DISPLAY_FAMILIES = {
        "Cambria", "Times New Roman", "Segoe UI", "Microsoft YaHei UI", "serif"
    };

    private final FontMgr fontMgr = FontMgr.getDefault();
    private final Shaper shaper = Shaper.makeBestAvailable(fontMgr);
    private final Typeface uiRegular;
    private final Typeface uiBold;
    private final Typeface displayBold;
    private final Map<String, Font> fontCache = new HashMap<>();
    private final Paint paint = new Paint();
    final StarlampHandImages handImages = new StarlampHandImages();
    private Image foldingPage;

    public void primeHand(java.util.List<cn.pixelmc.starlampcards.game.StarlampCard> cards) {
        handImages.prepareNext(this, cards);
    }

    public void dropFoldingPage() {
        if (foldingPage != null) foldingPage.close();
        foldingPage = null;
    }

    public void clearTableImages() {
        dropFoldingPage();
        handImages.close();
    }

    /** Freeze the last lobby layout in its own context. Keep the world backdrop live while
     * folding, without rasterizing new sizes of every label on each animation frame. */
    public void foldLobby(
            Canvas c, int w, int h, float t, java.util.function.Consumer<Canvas> painter) {
        if (foldingPage == null) {
            try (Surface owner = c.getSurface()) {
                if (owner == null) return;
                int width = owner.getWidth(), height = owner.getHeight();
                try (Surface sheet = owner.makeSurface(width, height)) {
                    if (sheet == null) return;
                    Canvas paper = sheet.getCanvas();
                    paper.clear(0);
                    paper.scale((float) width / w, (float) height / h);
                    painter.accept(paper);
                    foldingPage = sheet.makeImageSnapshot();
                }
            }
        }
        if (foldingPage == null) return;
        float scale = 1 - .65f * t;
        Rect target =
                Rect.makeXYWH(
                        w * (1 - scale) * .5f,
                        h * ((1 - scale) * .5f - .10f * t),
                        w * scale,
                        h * scale);
        c.drawImageRect(
                foldingPage,
                Rect.makeWH(foldingPage.getWidth(), foldingPage.getHeight()),
                target,
                SamplingMode.LINEAR,
                fill(withAlpha(0xFFFFFFFF, 1 - t)),
                false);
    }

    public void setPixelScale(float density) {
        handImages.resolution(density);
    }

    public StarlampDraw() {
        this.uiRegular = pickTypeface(UI_FAMILIES, FontStyle.NORMAL);
        this.uiBold = pickTypeface(UI_FAMILIES, FontStyle.BOLD);
        this.displayBold = pickTypeface(DISPLAY_FAMILIES, FontStyle.BOLD);
    }

    private Typeface pickTypeface(String[] names, FontStyle style) {
        for (String name : names) {
            Typeface tf = fontMgr.matchFamilyStyle(name, style);
            if (tf != null) {
                return tf;
            }
        }
        return fontMgr.matchFamilyStyle(null, style);
    }

    public Font font(float size, boolean bold, boolean display) {
        String key = (display ? "d" : (bold ? "b" : "r")) + ":" + Math.round(size * 10);
        return fontCache.computeIfAbsent(
                key,
                k -> {
                    Typeface tf = display ? displayBold : (bold ? uiBold : uiRegular);
                    Font f = new Font(tf, size);
                    f.setSubpixel(true);
                    f.setEdging(FontEdging.ANTI_ALIAS);
                    return f;
                });
    }

    public Paint fill(int color) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setMode(PaintMode.FILL);
        paint.setColor(color);
        return paint;
    }

    public Paint stroke(int color, float width) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setMode(PaintMode.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(PaintStrokeCap.ROUND);
        paint.setStrokeJoin(PaintStrokeJoin.ROUND);
        paint.setColor(color);
        return paint;
    }

    public void fillRRect(Canvas c, float x, float y, float w, float h, float r, int color) {
        c.drawRRect(RRect.makeXYWH(x, y, w, h, r), fill(color));
    }

    public void strokeRRect(
            Canvas c, float x, float y, float w, float h, float r, int color, float width) {
        c.drawRRect(RRect.makeXYWH(x, y, w, h, r), stroke(color, width));
    }

    public void fillLinearRRect(
            Canvas c,
            float x,
            float y,
            float w,
            float h,
            float r,
            float x0,
            float y0,
            float x1,
            float y1,
            int[] colors,
            float[] stops) {
        try (Shader shader = Shader.makeLinearGradient(x0, y0, x1, y1, colors, stops)) {
            Paint p = fill(0xFFFFFFFF);
            p.setShader(shader);
            c.drawRRect(RRect.makeXYWH(x, y, w, h, r), p);
            p.setShader(null);
        }
    }

    public void fillShadowRRect(
            Canvas c,
            float x,
            float y,
            float w,
            float h,
            float r,
            float dx,
            float dy,
            float blur,
            int color) {
        try (MaskFilter mf = MaskFilter.makeBlur(FilterBlurMode.NORMAL, blur)) {
            Paint p = fill(color);
            p.setMaskFilter(mf);
            c.drawRRect(RRect.makeXYWH(x + dx, y + dy, w, h, r), p);
            p.setMaskFilter(null);
        }
    }

    public void drawGlowCircle(
            Canvas c, float cx, float cy, float radius, int centerColor, int edgeColor) {
        try (Shader shader =
                Shader.makeRadialGradient(
                        cx, cy, radius, new int[] {centerColor, edgeColor}, new float[] {0f, 1f})) {
            Paint p = fill(0xFFFFFFFF);
            p.setShader(shader);
            c.drawCircle(cx, cy, radius, p);
            p.setShader(null);
        }
    }

    public float measureText(String text, float size, boolean bold, boolean display) {
        if (text == null || text.isEmpty()) return 0f;
        try (TextLine line = shaper.shapeLine(text, font(size, bold, display))) {
            return line.getWidth();
        }
    }

    public void drawTextLeft(
            Canvas c, String text, float x, float baselineY, float size, boolean bold, int color) {
        drawTextLeft(c, text, x, baselineY, size, bold, false, color);
    }

    public void drawTextLeft(
            Canvas c,
            String text,
            float x,
            float baselineY,
            float size,
            boolean bold,
            boolean display,
            int color) {
        if (text == null || text.isEmpty()) return;
        try (TextLine line = shaper.shapeLine(text, font(size, bold, display))) {
            c.drawTextLine(line, x, baselineY, fill(color));
        }
    }

    /**
     * Draws short text (such as a card numeral or symbol) centered by its EXACT ink bounding box,
     * eliminating font ascender/descender drift. Returns the ink bounds shifted to canvas space.
     */
    public Rect drawInkCentered(
            Canvas c,
            String text,
            float cx,
            float cy,
            float size,
            boolean bold,
            boolean display,
            int color) {
        if (text == null || text.isEmpty()) return Rect.makeXYWH(cx, cy, 0f, 0f);
        Font f = font(size, bold, display);
        short[] glyphs = f.getStringGlyphs(text);
        if (glyphs.length == 0) {
            drawTextCentered(c, text, cx, cy, size, bold, display, color);
            return Rect.makeXYWH(cx, cy, 0f, 0f);
        }
        float[] widths = f.getWidths(glyphs);
        Rect[] gBounds = f.getBounds(glyphs);
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        float penX = 0f;
        for (int i = 0; i < glyphs.length; i++) {
            Rect gb = gBounds[i];
            if (gb != null && gb.getWidth() > 0f && gb.getHeight() > 0f) {
                minX = Math.min(minX, penX + gb.getLeft());
                maxX = Math.max(maxX, penX + gb.getRight());
                minY = Math.min(minY, gb.getTop());
                maxY = Math.max(maxY, gb.getBottom());
            }
            penX += widths[i];
        }
        if (!Float.isFinite(minX)) {
            drawTextCentered(c, text, cx, cy, size, bold, display, color);
            return Rect.makeXYWH(cx, cy, 0f, 0f);
        }
        float drawX = cx - (minX + maxX) * 0.5f;
        float drawY = cy - (minY + maxY) * 0.5f;
        c.drawString(text, drawX, drawY, f, fill(color));
        return Rect.makeLTRB(drawX + minX, drawY + minY, drawX + maxX, drawY + maxY);
    }

    public void drawTextCentered(
            Canvas c,
            String text,
            float cx,
            float cy,
            float size,
            boolean bold,
            boolean display,
            int color) {
        if (text == null || text.isEmpty()) return;
        Font f = font(size, bold, display);
        try (TextLine line = shaper.shapeLine(text, f)) {
            FontMetrics m = f.getMetrics();
            float baseline = cy - (m.getAscent() + m.getDescent()) * 0.5f;
            c.drawTextLine(line, cx - line.getWidth() * 0.5f, baseline, fill(color));
        }
    }

    public void drawTextRight(
            Canvas c,
            String text,
            float rightX,
            float baselineY,
            float size,
            boolean bold,
            boolean display,
            int color) {
        if (text == null || text.isEmpty()) return;
        try (TextLine line = shaper.shapeLine(text, font(size, bold, display))) {
            c.drawTextLine(line, rightX - line.getWidth(), baselineY, fill(color));
        }
    }

    /**
     * Draws left-aligned text backed by a soft blurred contrast halo (no harsh offset black shadow)
     * so transparent HUD tags stay legible over bright snow or tabletop highlights.
     */
    public void drawTextLeftWithSoftGlow(
            Canvas c,
            String text,
            float x,
            float baselineY,
            float size,
            boolean bold,
            boolean display,
            int textColor,
            int glowColor,
            float glowSigma) {
        if (text == null || text.isEmpty()) return;
        try (TextLine line = shaper.shapeLine(text, font(size, bold, display))) {
            if ((glowColor >>> 24) > 0 && glowSigma > 0.1f) {
                try (MaskFilter mf = MaskFilter.makeBlur(FilterBlurMode.NORMAL, glowSigma)) {
                    Paint gp = fill(glowColor);
                    gp.setMaskFilter(mf);
                    c.drawTextLine(line, x, baselineY + 0.8f, gp);
                    gp.setMaskFilter(null);
                }
            }
            c.drawTextLine(line, x, baselineY, fill(textColor));
        }
    }

    /**
     * Draws centered text backed by a soft blurred contrast halo for transparent tabletop labels.
     */
    public void drawTextCenteredWithSoftGlow(
            Canvas c,
            String text,
            float cx,
            float cy,
            float size,
            boolean bold,
            boolean display,
            int textColor,
            int glowColor,
            float glowSigma) {
        if (text == null || text.isEmpty()) return;
        Font f = font(size, bold, display);
        try (TextLine line = shaper.shapeLine(text, f)) {
            FontMetrics m = f.getMetrics();
            float drawX = cx - line.getWidth() * 0.5f;
            float baseline = cy - (m.getAscent() + m.getDescent()) * 0.5f;
            if ((glowColor >>> 24) > 0 && glowSigma > 0.1f) {
                try (MaskFilter mf = MaskFilter.makeBlur(FilterBlurMode.NORMAL, glowSigma)) {
                    Paint gp = fill(glowColor);
                    gp.setMaskFilter(mf);
                    c.drawTextLine(line, drawX, baseline + 0.8f, gp);
                    gp.setMaskFilter(null);
                }
            }
            c.drawTextLine(line, drawX, baseline, fill(textColor));
        }
    }

    /** Clean 1px horizontal HUB divider line. */
    public void drawDividerH(Canvas c, float x0, float x1, float y, int color) {
        Paint p = stroke(color, 1.0f);
        p.setStrokeCap(PaintStrokeCap.BUTT);
        c.drawLine(x0, y, x1, y, p);
    }

    /**
     * Draws a crisp left-edge HUB accent spine clipped cleanly to the card's rounded rectangle
     * (used for Toast notification cards, Rank-1 champion rows, and active hover highlight rows).
     */
    public void drawLeftAccentSpine(
            Canvas c,
            float x,
            float y,
            float w,
            float h,
            float r,
            float spineWidth,
            int spineColor) {
        if (w <= 0f || h <= 0f || spineWidth <= 0f || (spineColor >>> 24) == 0) return;
        c.save();
        c.clipRRect(RRect.makeXYWH(x, y, w, h, r), true);
        c.drawRect(Rect.makeXYWH(x, y, spineWidth, h), fill(spineColor));
        c.restore();
    }

    // =========================================================================
    // Crisp Anti-Aliased Vector Micro-Icons (HUB Winter Station)
    // =========================================================================

    /**
     * Refined 4-point Starlamp emblem with delicate outer halo ring, concave 4-point star rays, and
     * warm core jewel.
     */
    public void drawIconStarlamp(
            Canvas c, float cx, float cy, float radius, int goldColor, int coreColor) {
        float ringR = radius * 0.92f;
        c.drawCircle(
                cx,
                cy,
                ringR,
                stroke(multiplyAlpha(goldColor, 0.42f), Math.max(1.0f, radius * 0.08f)));
        // Concave 4-point star using smooth quadratic curves
        float outer = radius * 0.82f;
        float mid = radius * 0.21f;
        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(cx, cy - outer);
            pb.quadTo(cx + mid * 0.65f, cy - mid * 0.65f, cx + outer, cy);
            pb.quadTo(cx + mid * 0.65f, cy + mid * 0.65f, cx, cy + outer);
            pb.quadTo(cx - mid * 0.65f, cy + mid * 0.65f, cx - outer, cy);
            pb.quadTo(cx - mid * 0.65f, cy - mid * 0.65f, cx, cy - outer);
            pb.closePath();
            try (Path star = pb.build()) {
                c.drawPath(star, fill(goldColor));
            }
        }
        // Subtle 45-degree micro rays
        float subR = radius * 0.42f;
        c.save();
        rotateAround(c, 45f, cx, cy);
        drawStarSparkle(c, cx, cy, subR, radius * 0.09f, multiplyAlpha(coreColor, 0.75f));
        c.restore();
        c.drawCircle(cx, cy, Math.max(1.4f, radius * 0.16f), fill(coreColor));
    }

    /** Crisp anti-aliased close (×) icon centered at (cx, cy). */
    public void drawIconCloseX(
            Canvas c, float cx, float cy, float size, int color, float strokeWidth) {
        float half = size * 0.5f;
        Paint p = stroke(color, strokeWidth);
        c.drawLine(cx - half, cy - half, cx + half, cy + half, p);
        c.drawLine(cx + half, cy - half, cx - half, cy + half, p);
    }

    /** Crisp anti-aliased plus (+) icon centered at (cx, cy). */
    public void drawIconPlus(
            Canvas c, float cx, float cy, float size, int color, float strokeWidth) {
        float half = size * 0.5f;
        Paint p = stroke(color, strokeWidth);
        c.drawLine(cx - half, cy, cx + half, cy, p);
        c.drawLine(cx, cy - half, cx, cy + half, p);
    }

    /** Crisp anti-aliased minus (−) icon centered at (cx, cy). */
    public void drawIconMinus(
            Canvas c, float cx, float cy, float size, int color, float strokeWidth) {
        float half = size * 0.5f;
        c.drawLine(cx - half, cy, cx + half, cy, stroke(color, strokeWidth));
    }

    /** Crisp anti-aliased checkmark (✓) icon centered at (cx, cy). */
    public void drawIconCheck(
            Canvas c, float cx, float cy, float size, int color, float strokeWidth) {
        float r = size * 0.5f;
        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(cx - r * 0.85f, cy + r * 0.05f);
            pb.lineTo(cx - r * 0.18f, cy + r * 0.72f);
            pb.lineTo(cx + r * 0.90f, cy - r * 0.62f);
            try (Path path = pb.build()) {
                c.drawPath(path, stroke(color, strokeWidth));
            }
        }
    }

    /**
     * Clean HUB-style rounded speech-bubble vector icon with bottom-left pointer tail and 3 subtle
     * dots inside.
     */
    public void drawIconChatBubble(
            Canvas c, float cx, float cy, float size, int color, float strokeWidth) {
        float w = size;
        float h = size * 0.78f;
        float x = cx - w * 0.5f;
        float y = cy - h * 0.56f;
        float r = Math.max(2.5f, h * 0.34f);

        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(x + r, y);
            pb.lineTo(x + w - r, y);
            pb.quadTo(x + w, y, x + w, y + r);
            pb.lineTo(x + w, y + h - r);
            pb.quadTo(x + w, y + h, x + w - r, y + h);
            pb.lineTo(x + w * 0.42f, y + h);
            pb.lineTo(x + w * 0.18f, y + h + size * 0.20f);
            pb.lineTo(x + w * 0.22f, y + h);
            pb.lineTo(x + r * 0.75f, y + h);
            pb.quadTo(x, y + h, x, y + h - r);
            pb.lineTo(x, y + r);
            pb.quadTo(x, y, x + r, y);
            pb.closePath();
            try (Path outline = pb.build()) {
                c.drawPath(outline, stroke(color, strokeWidth));
            }
        }
        float dotR = Math.max(0.95f, size * 0.062f);
        float dotY = y + h * 0.50f;
        float dotGap = size * 0.21f;
        Paint dotPaint = fill(color);
        c.drawCircle(cx - dotGap, dotY, dotR, dotPaint);
        c.drawCircle(cx, dotY, dotR, dotPaint);
        c.drawCircle(cx + dotGap, dotY, dotR, dotPaint);
    }

    /**
     * Smooth curved directional arc with a crisp anti-aliased arrowhead at the leading tip (used
     * for clockwise / counter-clockwise Turn Compass motion arcs).
     */
    public void drawIconDirectionArc(
            Canvas c,
            float cx,
            float cy,
            float radius,
            float startDeg,
            float sweepDeg,
            boolean counterClockwise,
            int color,
            float strokeWidth) {
        float signedSweep = counterClockwise ? -Math.abs(sweepDeg) : Math.abs(sweepDeg);
        Rect oval = Rect.makeLTRB(cx - radius, cy - radius, cx + radius, cy + radius);
        Paint p = stroke(color, strokeWidth);
        c.drawArc(
                oval.getLeft(),
                oval.getTop(),
                oval.getRight(),
                oval.getBottom(),
                startDeg,
                signedSweep,
                false,
                p);

        double tipRad = Math.toRadians(startDeg + signedSweep);
        float tipX = cx + (float) Math.cos(tipRad) * radius;
        float tipY = cy + (float) Math.sin(tipRad) * radius;
        // Tangent unit vector along arc travel direction
        double dirSign = counterClockwise ? -1.0 : 1.0;
        double tx = -Math.sin(tipRad) * dirSign;
        double ty = Math.cos(tipRad) * dirSign;
        // Normal pointing outward from center
        double nx = Math.cos(tipRad);
        double ny = Math.sin(tipRad);

        float headLen = Math.max(3.6f, strokeWidth * 2.5f);
        float headWing = headLen * 0.58f;
        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(
                    (float) (tipX - tx * headLen + nx * headWing),
                    (float) (tipY - ty * headLen + ny * headWing));
            pb.lineTo(tipX, tipY);
            pb.lineTo(
                    (float) (tipX - tx * headLen - nx * headWing),
                    (float) (tipY - ty * headLen - ny * headWing));
            try (Path arrow = pb.build()) {
                c.drawPath(arrow, p);
            }
        }
    }

    /** Refined 3-peak Winter Station crown / champion emblem centered at (cx, cy). */
    public void drawIconCrown(Canvas c, float cx, float cy, float size, int color) {
        float w = size;
        float h = size * 0.68f;
        float left = cx - w * 0.5f;
        float right = cx + w * 0.5f;
        float top = cy - h * 0.5f;
        float bottom = cy + h * 0.5f;
        float bandTop = bottom - h * 0.22f;

        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(left + w * 0.08f, bandTop);
            pb.lineTo(left, top + h * 0.18f);
            pb.lineTo(cx - w * 0.20f, top + h * 0.48f);
            pb.lineTo(cx, top);
            pb.lineTo(cx + w * 0.20f, top + h * 0.48f);
            pb.lineTo(right, top + h * 0.18f);
            pb.lineTo(right - w * 0.08f, bandTop);
            pb.closePath();
            try (Path crown = pb.build()) {
                c.drawPath(crown, fill(color));
            }
        }
        // Clean base band
        fillRRect(
                c,
                left + w * 0.08f,
                bandTop + 1.2f,
                w * 0.84f,
                Math.max(1.8f, h * 0.18f),
                1.2f,
                color);
        // Three delicate peak jewels
        float dotR = Math.max(1.0f, size * 0.065f);
        Paint jp = fill(lerpColor(color, 0xFFFFFFFF, 0.35f));
        c.drawCircle(cx, top - dotR * 0.5f, dotR * 1.15f, jp);
        c.drawCircle(left, top + h * 0.16f - dotR * 0.4f, dotR * 0.9f, jp);
        c.drawCircle(right, top + h * 0.16f - dotR * 0.4f, dotR * 0.9f, jp);
    }

    /**
     * Crisp miniature card (or fanned twin-card) silhouette icon for opponent tags, seat summaries,
     * and deck badges.
     */
    public void drawIconCardSilhouette(
            Canvas c,
            float cx,
            float cy,
            float height,
            int fillColor,
            int borderColor,
            boolean stacked) {
        float h = Math.max(8f, height);
        float w = h * 0.70f;
        float r = Math.max(1.6f, w * 0.18f);
        if (stacked) {
            c.save();
            rotateAround(c, -11f, cx - w * 0.14f, cy + h * 0.04f);
            float bx = cx - w * 0.56f;
            float by = cy - h * 0.48f;
            fillRRect(c, bx, by, w, h, r, multiplyAlpha(fillColor, 0.68f));
            if ((borderColor >>> 24) > 0) {
                strokeRRect(c, bx, by, w, h, r, multiplyAlpha(borderColor, 0.72f), 0.95f);
            }
            c.restore();
        }
        c.save();
        if (stacked) {
            rotateAround(c, 5f, cx + w * 0.08f, cy);
        }
        float fx = cx - w * (stacked ? 0.40f : 0.50f);
        float fy = cy - h * 0.50f;
        fillRRect(c, fx, fy, w, h, r, fillColor);
        if ((borderColor >>> 24) > 0) {
            strokeRRect(c, fx, fy, w, h, r, borderColor, 1.0f);
        }
        // Subtle inner diamond pip
        drawStarSparkle(
                c,
                fx + w * 0.5f,
                fy + h * 0.5f,
                w * 0.24f,
                w * 0.09f,
                multiplyAlpha(borderColor, 0.85f));
        c.restore();
    }

    /** Clean miniature clock vector icon centered at (cx, cy). */
    public void drawIconClock(
            Canvas c, float cx, float cy, float radius, int color, float strokeWidth) {
        Paint p = stroke(color, strokeWidth);
        c.drawCircle(cx, cy, radius, p);
        c.drawLine(cx, cy, cx, cy - radius * 0.56f, p);
        c.drawLine(cx, cy, cx + radius * 0.44f, cy + radius * 0.18f, p);
    }

    public static void rotateAround(Canvas c, float degrees, float cx, float cy) {
        c.translate(cx, cy);
        c.rotate(degrees);
        c.translate(-cx, -cy);
    }

    /** Crisp 4-point diamond/star sparkle motif matching the Starlamp card table. */
    public void drawStarSparkle(
            Canvas c, float cx, float cy, float outerR, float innerR, int color) {
        try (PathBuilder pb = new PathBuilder()) {
            for (int i = 0; i < 8; i++) {
                double angle = -Math.PI / 2.0 + i * Math.PI / 4.0;
                float r = (i % 2 == 0) ? outerR : innerR;
                float px = cx + (float) Math.cos(angle) * r;
                float py = cy + (float) Math.sin(angle) * r;
                if (i == 0) pb.moveTo(px, py);
                else pb.lineTo(px, py);
            }
            pb.closePath();
            try (Path path = pb.build()) {
                c.drawPath(path, fill(color));
            }
        }
    }

    /** 8-point Starlamp compass emblem echoing the 3D table centerpiece. */
    public void drawCompassEmblem(
            Canvas c, float cx, float cy, float radius, int goldColor, int diamondColor) {
        // Outer diamond ring
        c.drawCircle(cx, cy, radius * 0.92f, stroke(diamondColor, Math.max(1.2f, radius * 0.06f)));
        // 4 diagonal diamond rays
        c.save();
        rotateAround(c, 45f, cx, cy);
        drawStarSparkle(c, cx, cy, radius * 0.64f, radius * 0.16f, diamondColor);
        c.restore();
        // 4 cardinal warm-gold rays
        drawStarSparkle(c, cx, cy, radius * 0.86f, radius * 0.22f, goldColor);
        // Luminous core jewel
        c.drawCircle(cx, cy, radius * 0.17f, fill(0xFFFFF8D6));
        c.drawCircle(cx, cy, radius * 0.17f, stroke(goldColor, 1.2f));
    }

    public static int withAlpha(int argb, float alpha01) {
        int a = Math.max(0, Math.min(255, Math.round(alpha01 * 255f)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    public static int multiplyAlpha(int argb, float factor) {
        int origA = (argb >>> 24) & 0xFF;
        int a = Math.max(0, Math.min(255, Math.round(origA * Math.max(0f, Math.min(1f, factor)))));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    public static int lerpColor(int c0, int c1, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        int a0 = (c0 >>> 24) & 0xFF,
                r0 = (c0 >>> 16) & 0xFF,
                g0 = (c0 >>> 8) & 0xFF,
                b0 = c0 & 0xFF;
        int a1 = (c1 >>> 24) & 0xFF,
                r1 = (c1 >>> 16) & 0xFF,
                g1 = (c1 >>> 8) & 0xFF,
                b1 = c1 & 0xFF;
        int a = Math.round(a0 + (a1 - a0) * k);
        int r = Math.round(r0 + (r1 - r0) * k);
        int g = Math.round(g0 + (g1 - g0) * k);
        int b = Math.round(b0 + (b1 - b0) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int saveLayerAlpha(Canvas c, Rect bounds, float alpha01) {
        int a = Math.max(0, Math.min(255, Math.round(alpha01 * 255f)));
        if (a >= 255) {
            return c.save();
        }
        return c.saveLayerAlpha(bounds, a);
    }

    /**
     * Builds an architectural 45-degree chamfered octagon rectangle path (zero cheap balloon
     * corners).
     */
    public Path buildChamferedPath(float x, float y, float w, float h, float cut) {
        float c0 = Math.max(0f, Math.min(cut, Math.min(w, h) * 0.45f));
        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(x + c0, y);
            pb.lineTo(x + w - c0, y);
            pb.lineTo(x + w, y + c0);
            pb.lineTo(x + w, y + h - c0);
            pb.lineTo(x + w - c0, y + h);
            pb.lineTo(x + c0, y + h);
            pb.lineTo(x, y + h - c0);
            pb.lineTo(x, y + c0);
            pb.closePath();
            return pb.build();
        }
    }

    public void fillChamfered(Canvas c, float x, float y, float w, float h, float cut, int color) {
        try (Path p = buildChamferedPath(x, y, w, h, cut)) {
            c.drawPath(p, fill(color));
        }
    }

    public void strokeChamfered(
            Canvas c, float x, float y, float w, float h, float cut, int color, float width) {
        try (Path p = buildChamferedPath(x, y, w, h, cut)) {
            c.drawPath(p, stroke(color, width));
        }
    }

    public void fillLinearChamfered(
            Canvas c,
            float x,
            float y,
            float w,
            float h,
            float cut,
            float x0,
            float y0,
            float x1,
            float y1,
            int[] colors,
            float[] stops) {
        try (Path path = buildChamferedPath(x, y, w, h, cut);
                Shader shader = Shader.makeLinearGradient(x0, y0, x1, y1, colors, stops)) {
            Paint p = fill(0xFFFFFFFF);
            p.setShader(shader);
            c.drawPath(path, p);
            p.setShader(null);
        }
    }

    public void fillShadowChamfered(
            Canvas c,
            float x,
            float y,
            float w,
            float h,
            float cut,
            float dx,
            float dy,
            float blur,
            int color) {
        try (Path path = buildChamferedPath(x + dx, y + dy, w, h, cut);
                MaskFilter mf = MaskFilter.makeBlur(FilterBlurMode.NORMAL, blur)) {
            Paint p = fill(color);
            p.setMaskFilter(mf);
            c.drawPath(path, p);
            p.setMaskFilter(null);
        }
    }

    public void drawPill(
            Canvas c,
            float cx,
            float cy,
            float h,
            float padX,
            String text,
            float fontSize,
            boolean bold,
            int bgColor,
            int borderColor,
            int textColor) {
        float tw = measureText(text, fontSize, bold, false);
        float w = tw + padX * 2f;
        float x = cx - w * 0.5f;
        float y = cy - h * 0.5f;
        float cut = Math.min(5f, h * 0.22f);
        fillChamfered(c, x, y, w, h, cut, bgColor);
        if ((borderColor >>> 24) > 0) {
            strokeChamfered(c, x, y, w, h, cut, borderColor, 1.1f);
        }
        drawTextCentered(c, text, cx, cy, fontSize, bold, false, textColor);
    }

    @Override
    public void close() {
        for (Font f : fontCache.values()) {
            f.close();
        }
        fontCache.clear();
        clearTableImages();
        paint.close();
        shaper.close();
    }
}

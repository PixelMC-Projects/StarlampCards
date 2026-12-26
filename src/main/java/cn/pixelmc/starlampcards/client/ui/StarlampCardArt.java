/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;
import cn.pixelmc.starlampcards.game.StarlampCard.CardKind;

import io.github.humbleui.skija.*;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;

/**
 * High-craft Winter-Station artisan Skija card renderer for Starlamp Cards (星灯纸牌). Features warm
 * cotton cardstock borders, subtle geometric lattice watermarks, filigree corner ornaments,
 * double-rimmed centerpiece medallions, exact ink-centered lining numerals, and gilded
 * midnight-indigo wild cards.
 */
public final class StarlampCardArt {
    private static final int PAPER_IVORY = 0xFFF7F2E7;
    private static final int PAPER_WARM = 0xFFEDE4D2;
    private static final int GOLD_BRIGHT = 0xFFF7D57E;
    private static final int GOLD_MID = 0xFFD9A645;
    private static final int DIAMOND_ICE = 0xFF7BE8DF;
    private static final int DIAMOND_GLINT = 0xFFD9FFFC;

    private StarlampCardArt() {}

    /** Renders a face-up Starlamp card with optional hover highlight (always crisp and bright). */
    public static void drawCard(
            Canvas c,
            StarlampDraw d,
            StarlampCard card,
            float x,
            float y,
            float w,
            float h,
            boolean playable,
            boolean hovered) {
        drawCard(c, d, card, null, x, y, w, h, playable, hovered);
    }

    /**
     * Renders a face-up Starlamp card. When {@code chosenWildSuit} is non-null on a WILD_COLOR card
     * (after it has been played onto the table), the card background adopts the chosen suit color
     * while preserving the four-color rosette emblem!
     */
    public static void drawCard(
            Canvas c,
            StarlampDraw d,
            StarlampCard card,
            CardColor chosenWildSuit,
            float x,
            float y,
            float w,
            float h,
            boolean playable,
            boolean hovered) {
        shadow(c, d, x, y, w, h, Math.max(4f, w * .052f), hovered);
        face(c, d, card, chosenWildSuit, x, y, w, h, hovered);
    }

    static void shadow(
            Canvas c,
            StarlampDraw d,
            float x,
            float y,
            float w,
            float h,
            float radius,
            boolean hovered) {
        // Drop shadow or warm diamond-gold hover halo
        if (hovered) {
            d.fillShadowRRect(c, x, y, w, h, radius, 0f, 10f, 16f, 0x66060C18);
            d.fillShadowRRect(
                    c, x - 2f, y - 2f, w + 4f, h + 4f, radius + 2f, 0f, 0f, 10f, 0x887BE8DF);
        } else {
            d.fillShadowRRect(c, x, y, w, h, radius, 0f, 6f, 10f, 0x55060C18);
        }
    }

    static void face(
            Canvas c,
            StarlampDraw d,
            StarlampCard card,
            CardColor chosenWildSuit,
            float x,
            float y,
            float w,
            float h,
            boolean hovered) {
        float radius = Math.max(4f, w * .052f);
        float border = Math.max(4.5f, w * .052f);
        c.save();
        // Outer luxury cream cotton-paper cardstock body
        d.fillLinearRRect(
                c,
                x,
                y,
                w,
                h,
                radius,
                x,
                y,
                x,
                y + h,
                new int[] {PAPER_IVORY, PAPER_WARM},
                new float[] {0f, 1f});

        // Inner colored face
        float ix = x + border;
        float iy = y + border;
        float iw = w - border * 2f;
        float ih = h - border * 2f;
        float ir = Math.max(3f, radius - border * 0.65f);
        float cx = x + w * 0.5f;
        float cy = y + h * 0.5f;

        boolean wild = card.kind().isWild();
        boolean tintedWild =
                card.kind() == CardKind.WILD_COLOR
                        && chosenWildSuit != null
                        && chosenWildSuit.isSuit();
        if (tintedWild) {
            d.fillLinearRRect(
                    c,
                    ix,
                    iy,
                    iw,
                    ih,
                    ir,
                    ix,
                    iy,
                    ix + iw * 0.35f,
                    iy + ih,
                    new int[] {chosenWildSuit.primary, chosenWildSuit.deep},
                    new float[] {0f, 1f});
        } else if (wild) {
            d.fillLinearRRect(
                    c,
                    ix,
                    iy,
                    iw,
                    ih,
                    ir,
                    ix,
                    iy,
                    ix + iw,
                    iy + ih,
                    new int[] {0xFF1D2748, 0xFF2B3A66, 0xFF19203A},
                    new float[] {0f, 0.52f, 1f});
        } else {
            CardColor col = card.color();
            d.fillLinearRRect(
                    c,
                    ix,
                    iy,
                    iw,
                    ih,
                    ir,
                    ix,
                    iy,
                    ix + iw * 0.35f,
                    iy + ih,
                    new int[] {col.primary, col.deep},
                    new float[] {0f, 1f});
        }

        // Clipped interior decorative print layers
        c.save();
        c.clipRRect(RRect.makeXYWH(ix, iy, iw, ih, ir), ClipMode.INTERSECT, true);

        // Soft paper-light bloom at upper center
        d.drawGlowCircle(
                c, cx, iy + ih * 0.34f, iw * 0.92f, wild ? 0x267BE8DF : 0x2BFFF7E2, 0x00FFFFFF);

        // Subtle diamond-trellis winter watermark pattern on suit cards (adds tactile depth!)
        if (!wild) {
            drawSubtleDiamondLattice(c, d, ix, iy, iw, ih, 0x16FFF9EC);
        }

        // Ornate inner double-frame & filigree corner brackets
        float inset = Math.max(4f, w * 0.048f);
        float fx = ix + inset;
        float fy = iy + inset;
        float fw = iw - inset * 2f;
        float fh = ih - inset * 2f;
        float fr = Math.max(2f, ir - inset * 0.5f);

        int outerFrameCol = wild ? 0xBBEDCB74 : 0x77FFF4DC;
        int innerFrameCol = wild ? 0x447BE8DF : 0x33FFF4DC;
        d.strokeRRect(c, fx, fy, fw, fh, fr, outerFrameCol, Math.max(1.0f, w * 0.011f));
        d.strokeRRect(
                c,
                fx + 3f,
                fy + 3f,
                fw - 6f,
                fh - 6f,
                Math.max(1.5f, fr - 2f),
                innerFrameCol,
                Math.max(0.75f, w * 0.007f));

        // Decorative corner filigree arcs + winter diamond sparkles (top-right & bottom-left)
        float starR = Math.max(2.8f, w * 0.036f);
        int starCol = wild ? DIAMOND_ICE : 0xCCFFF4D6;
        d.drawStarSparkle(
                c, fx + fw - inset * 1.65f, fy + inset * 1.65f, starR, starR * 0.30f, starCol);
        d.drawStarSparkle(
                c, fx + inset * 1.65f, fy + fh - inset * 1.65f, starR, starR * 0.30f, starCol);

        // Top & bottom symmetrical ornamental micro-dividers on every face-up card
        float divW = iw * 0.22f;
        float topDivY = fy + Math.max(9f, h * 0.068f);
        float botDivY = fy + fh - Math.max(9f, h * 0.068f);
        int divCol = wild ? 0x77F7D57E : 0x66FFF4DC;
        drawOrnamentalDivider(c, d, cx, topDivY, divW, divCol);
        drawOrnamentalDivider(c, d, cx, botDivY, divW, divCol);

        // Centerpiece ceremonial crest / medallion behind symbol
        drawCenterMedallion(c, d, card, cx, cy, iw, ih, wild);

        // Extra stardust dots on Wild cards
        if (wild) {
            float[][] dots = {{0.20f, 0.28f}, {0.82f, 0.35f}, {0.17f, 0.72f}, {0.78f, 0.75f}};
            for (float[] dot : dots) {
                c.drawCircle(
                        ix + iw * dot[0],
                        iy + ih * dot[1],
                        Math.max(1.2f, w * 0.012f),
                        d.fill(0xAAF7D57E));
            }
        }
        c.restore();

        // Center artwork per card kind (exact ink-centered!)
        drawCenterArtwork(c, d, card, cx, cy, w, h);

        // Top-left and bottom-right corner indices (vector icons for specials/wilds — zero tofu!)
        float cornerSize = Math.max(10.5f, w * 0.148f);
        float cornerCx = ix + Math.max(11f, w * 0.135f);
        float cornerCy = iy + Math.max(13f, h * 0.105f);
        int indexColor = wild ? GOLD_BRIGHT : PAPER_IVORY;

        drawCornerBadge(c, d, card, cornerCx, cornerCy, cornerSize, indexColor);
        c.save();
        StarlampDraw.rotateAround(c, 180f, cx, cy);
        drawCornerBadge(c, d, card, cornerCx, cornerCy, cornerSize, indexColor);
        c.restore();

        // Crisp outer cardstock edge + hover diamond rim (never dim cards in hand!)
        d.strokeRRect(
                c, x, y, w, h, radius, hovered ? DIAMOND_ICE : 0x443B2E22, hovered ? 2.4f : 1.1f);

        c.restore();
    }

    private static void drawCornerBadge(
            Canvas c,
            StarlampDraw d,
            StarlampCard card,
            float cx,
            float cy,
            float size,
            int color) {
        switch (card.kind()) {
            case NUMBER ->
                    d.drawInkCentered(
                            c, Integer.toString(card.number()), cx, cy, size, true, true, color);
            case DRAW_TWO ->
                    d.drawInkCentered(
                            c, "+2", cx + size * 0.15f, cy, size * 0.88f, true, true, color);
            case SKIP -> {
                float r = size * 0.34f;
                float sw = Math.max(1.4f, size * 0.11f);
                c.drawCircle(cx, cy, r, d.stroke(color, sw));
                float off = r * 0.68f;
                c.drawLine(cx - off, cy - off, cx + off, cy + off, d.stroke(color, sw));
            }
            case REVERSE -> {
                float r = size * 0.34f;
                float sw = Math.max(1.3f, size * 0.10f);
                Rect box = Rect.makeXYWH(cx - r, cy - r, r * 2f, r * 2f);
                drawOrbitalArrow(c, d, box, cx, cy, r, -150f, 122f, sw, size * 0.24f, size * 0.14f);
                drawOrbitalArrow(c, d, box, cx, cy, r, 30f, 122f, sw, size * 0.24f, size * 0.14f);
            }
            case WILD_COLOR -> {
                float r = size * 0.36f;
                d.drawStarSparkle(c, cx, cy, r, r * 0.34f, color);
            }
            case WILD_WHEEL -> {
                float r = size * 0.34f;
                c.drawCircle(cx, cy, r, d.stroke(color, Math.max(1.3f, size * 0.09f)));
                c.drawCircle(cx, cy, r * 0.42f, d.fill(DIAMOND_ICE));
            }
            case WILD_STARTIDE -> {
                float r = size * 0.38f;
                d.drawStarSparkle(c, cx, cy, r, r * 0.28f, DIAMOND_ICE);
                c.drawCircle(cx, cy, r * 0.20f, d.fill(color));
            }
        }
    }

    private static void drawSubtleDiamondLattice(
            Canvas c, StarlampDraw d, float ix, float iy, float iw, float ih, int color) {
        float step = Math.max(16f, iw * 0.17f);
        Paint p = d.stroke(color, 0.85f);
        for (float d0 = -ih; d0 < iw + ih; d0 += step) {
            c.drawLine(ix + d0, iy, ix + d0 + ih, iy + ih, p);
            c.drawLine(ix + d0, iy + ih, ix + d0 + ih, iy, p);
        }
    }

    private static void drawOrnamentalDivider(
            Canvas c, StarlampDraw d, float cx, float y, float width, int color) {
        Paint p = d.stroke(color, 1.0f);
        c.drawLine(cx - width * 0.5f, y, cx - 5.5f, y, p);
        c.drawLine(cx + 5.5f, y, cx + width * 0.5f, y, p);
        d.drawStarSparkle(c, cx, y, 3.2f, 1.1f, color);
    }

    private static void drawCenterMedallion(
            Canvas c,
            StarlampDraw d,
            StarlampCard card,
            float cx,
            float cy,
            float iw,
            float ih,
            boolean wild) {
        if (wild) {
            // Circular starry celestial halo on wild cards
            float r = iw * 0.39f;
            c.drawCircle(cx, cy, r, d.fill(0x280B1022));
            c.drawCircle(cx, cy, r, d.stroke(0x77F7D57E, Math.max(1.2f, iw * 0.012f)));
            c.drawCircle(cx, cy, r * 0.88f, d.stroke(0x337BE8DF, 0.9f));
            return;
        }

        // Rich Winter-Station layered medallion for suit cards (number & action):
        // 1. Subtle elongated vertical diamond lozenge backdrop
        float lx = iw * 0.41f;
        float ly = ih * 0.34f;
        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(cx, cy - ly);
            pb.lineTo(cx + lx, cy);
            pb.lineTo(cx, cy + ly);
            pb.lineTo(cx - lx, cy);
            pb.closePath();
            try (Path lozenge = pb.build()) {
                c.drawPath(lozenge, d.fill(0x160E0908));
                c.drawPath(lozenge, d.stroke(0x48FFF4DC, Math.max(1.0f, iw * 0.010f)));
            }
        }

        // 2. Inner luminous winter-parchment circle crest
        float r = iw * 0.345f;
        d.drawGlowCircle(c, cx, cy, r * 1.12f, 0x26FFF8E6, 0x00FFF8E6);
        c.drawCircle(cx, cy, r, d.fill(0x24FFF8E6));
        c.drawCircle(cx, cy, r, d.stroke(0x70FFF4DC, Math.max(1.2f, iw * 0.012f)));
        c.drawCircle(cx, cy, r * 0.86f, d.stroke(0x38FFF4DC, Math.max(0.8f, iw * 0.007f)));

        // 3. Cardinal diamond pips on the crest north/south/east/west tips
        float pipR = Math.max(2.2f, iw * 0.025f);
        d.drawStarSparkle(c, cx, cy - ly, pipR * 1.25f, pipR * 0.42f, 0xBBFFF4DC);
        d.drawStarSparkle(c, cx, cy + ly, pipR * 1.25f, pipR * 0.42f, 0xBBFFF4DC);
        d.drawStarSparkle(c, cx - lx, cy, pipR, pipR * 0.36f, 0x88FFF4DC);
        d.drawStarSparkle(c, cx + lx, cy, pipR, pipR * 0.36f, 0x88FFF4DC);
    }

    /** Renders the Starlamp Card Back matching the 3D table's diamond-and-gold compass rose. */
    public static void drawCardBack(Canvas c, StarlampDraw d, float x, float y, float w, float h) {
        float radius = Math.max(4f, w * 0.052f);
        float border = Math.max(4f, w * 0.052f);

        d.fillShadowRRect(c, x, y, w, h, radius, 0f, 5f, 9f, 0x55060C18);
        d.fillLinearRRect(
                c,
                x,
                y,
                w,
                h,
                radius,
                x,
                y,
                x,
                y + h,
                new int[] {PAPER_IVORY, PAPER_WARM},
                new float[] {0f, 1f});

        float ix = x + border;
        float iy = y + border;
        float iw = w - border * 2f;
        float ih = h - border * 2f;
        float ir = Math.max(3f, radius - border * 0.65f);

        d.fillLinearRRect(
                c,
                ix,
                iy,
                iw,
                ih,
                ir,
                ix,
                iy,
                ix + iw,
                iy + ih,
                new int[] {0xFF233058, 0xFF334778, 0xFF1C2545},
                new float[] {0f, 0.5f, 1f});

        c.save();
        c.clipRRect(RRect.makeXYWH(ix, iy, iw, ih, ir), ClipMode.INTERSECT, true);
        drawSubtleDiamondLattice(c, d, ix, iy, iw, ih, 0x167BE8DF);
        c.restore();

        float inset = Math.max(4f, w * 0.055f);
        d.strokeRRect(
                c,
                ix + inset,
                iy + inset,
                iw - inset * 2f,
                ih - inset * 2f,
                Math.max(2f, ir - inset * 0.5f),
                0xBB7BE8DF,
                Math.max(1f, w * 0.011f));
        d.strokeRRect(
                c,
                ix + inset * 1.65f,
                iy + inset * 1.65f,
                iw - inset * 3.3f,
                ih - inset * 3.3f,
                Math.max(1.5f, ir - inset),
                0x99F7D57E,
                Math.max(0.8f, w * 0.008f));

        float cx = x + w * 0.5f;
        float cy = y + h * 0.5f;
        d.drawCompassEmblem(c, cx, cy, w * 0.27f, GOLD_BRIGHT, DIAMOND_ICE);

        d.drawStarSparkle(c, cx, iy + ih * 0.18f, w * 0.036f, w * 0.012f, GOLD_BRIGHT);
        d.drawStarSparkle(c, cx, iy + ih * 0.82f, w * 0.036f, w * 0.012f, GOLD_BRIGHT);

        d.strokeRRect(c, x, y, w, h, radius, 0x443B2E22, 1.1f);
    }

    private static void drawCenterArtwork(
            Canvas c, StarlampDraw d, StarlampCard card, float cx, float cy, float w, float h) {
        switch (card.kind()) {
            case NUMBER -> {
                float numSize = w * 0.50f;
                String digit = Integer.toString(card.number());
                float targetY = (card.number() == 6 || card.number() == 9) ? (cy - h * 0.018f) : cy;
                // Letterpress deep shadow + crisp dead-centered lining numeral!
                d.drawInkCentered(
                        c, digit, cx + 1.8f, targetY + 2.6f, numSize, true, true, 0x66120A08);
                Rect inkBounds =
                        d.drawInkCentered(c, digit, cx, targetY, numSize, true, true, PAPER_IVORY);
                // Clean underline strictly BELOW the actual ink bottom of 6 and 9 (never
                // intersects!)
                if (card.number() == 6 || card.number() == 9) {
                    float uw = Math.max(w * 0.20f, inkBounds.getWidth() * 0.72f);
                    float uy = inkBounds.getBottom() + Math.max(4.5f, h * 0.028f);
                    float uh = Math.max(2.2f, w * 0.024f);
                    d.fillRRect(c, cx - uw * 0.5f, uy + 1f, uw, uh, uh * 0.5f, 0x44120A08);
                    d.fillRRect(c, cx - uw * 0.5f, uy, uw, uh, uh * 0.5f, 0xEEFFF5DC);
                }
            }
            case SKIP -> {
                float r = w * 0.215f;
                float sw = Math.max(3.8f, w * 0.056f);
                // Soft shadow
                c.drawCircle(cx + 1.5f, cy + 2.2f, r, d.stroke(0x55120A08, sw));
                // Crisp outer barrier ring + subtle beveled gold inner hairline
                c.drawCircle(cx, cy, r, d.stroke(PAPER_IVORY, sw));
                c.drawCircle(cx, cy, r + sw * 0.52f, d.stroke(0x55FFF4DC, 0.9f));
                float off = r * 0.68f;
                c.drawLine(
                        cx - off + 1f,
                        cy - off + 1.8f,
                        cx + off + 1f,
                        cy + off + 1.8f,
                        d.stroke(0x44120A08, sw));
                c.drawLine(cx - off, cy - off, cx + off, cy + off, d.stroke(PAPER_IVORY, sw));
            }
            case REVERSE -> {
                // Sculpted double-orbital reverse arrows with crisp, unmistakable arrowheads!
                float r = w * 0.215f;
                float sw = Math.max(3.4f, w * 0.048f);
                float headLen = Math.max(9.5f, w * 0.125f);
                float headHalfW = headLen * 0.58f;
                Rect arcBox = Rect.makeXYWH(cx - r, cy - r, r * 2f, r * 2f);

                // Arc 1: top-left sweeping clockwise to right (-145 deg -> -25 deg, sweep 120 deg)
                drawOrbitalArrow(c, d, arcBox, cx, cy, r, -150f, 118f, sw, headLen, headHalfW);
                // Arc 2: bottom-right sweeping clockwise to left (+30 deg -> +148 deg, sweep 118
                // deg)
                drawOrbitalArrow(c, d, arcBox, cx, cy, r, 30f, 118f, sw, headLen, headHalfW);

                // Tiny gleaming star in the orbit center
                d.drawStarSparkle(c, cx, cy, w * 0.052f, w * 0.018f, 0xEEFFF5DC);
            }
            case DRAW_TWO -> {
                float cw = w * 0.295f;
                float ch = h * 0.255f;
                float cr = Math.max(3.5f, w * 0.04f);
                // Back tilted mini card
                c.save();
                StarlampDraw.rotateAround(c, -12f, cx - cw * 0.25f, cy - ch * 0.16f);
                d.fillShadowRRect(
                        c, cx - cw * 0.74f, cy - ch * 0.66f, cw, ch, cr, 0f, 3f, 5f, 0x44000000);
                d.fillRRect(c, cx - cw * 0.74f, cy - ch * 0.66f, cw, ch, cr, 0xE6F7F0E0);
                d.strokeRRect(
                        c, cx - cw * 0.74f, cy - ch * 0.66f, cw, ch, cr, card.color().deep, 1.5f);
                d.strokeRRect(
                        c,
                        cx - cw * 0.74f + 3f,
                        cy - ch * 0.66f + 3f,
                        cw - 6f,
                        ch - 6f,
                        Math.max(1.5f, cr - 2f),
                        0x66A66F18,
                        0.9f);
                c.restore();

                // Front tilted mini card
                c.save();
                StarlampDraw.rotateAround(c, 9f, cx + cw * 0.22f, cy + ch * 0.14f);
                d.fillShadowRRect(
                        c, cx - cw * 0.28f, cy - ch * 0.36f, cw, ch, cr, 0f, 4f, 7f, 0x55000000);
                d.fillRRect(c, cx - cw * 0.28f, cy - ch * 0.36f, cw, ch, cr, PAPER_IVORY);
                d.strokeRRect(
                        c, cx - cw * 0.28f, cy - ch * 0.36f, cw, ch, cr, card.color().deep, 1.6f);
                d.strokeRRect(
                        c,
                        cx - cw * 0.28f + 3f,
                        cy - ch * 0.36f + 3f,
                        cw - 6f,
                        ch - 6f,
                        Math.max(1.5f, cr - 2f),
                        0x55A66F18,
                        0.9f);
                d.drawInkCentered(
                        c,
                        "+2",
                        cx + cw * 0.22f,
                        cy + ch * 0.14f,
                        w * 0.165f,
                        true,
                        true,
                        card.color().deep);
                c.restore();
            }
            case WILD_COLOR -> {
                float r = w * 0.265f;
                Rect box = Rect.makeXYWH(cx - r, cy - r, r * 2f, r * 2f);
                c.drawArc(
                        box.getLeft(),
                        box.getTop(),
                        box.getRight(),
                        box.getBottom(),
                        -90f,
                        90f,
                        true,
                        d.fill(CardColor.AMBER.primary));
                c.drawArc(
                        box.getLeft(),
                        box.getTop(),
                        box.getRight(),
                        box.getBottom(),
                        0f,
                        90f,
                        true,
                        d.fill(CardColor.FROST.primary));
                c.drawArc(
                        box.getLeft(),
                        box.getTop(),
                        box.getRight(),
                        box.getBottom(),
                        90f,
                        90f,
                        true,
                        d.fill(CardColor.CRIMSON.primary));
                c.drawArc(
                        box.getLeft(),
                        box.getTop(),
                        box.getRight(),
                        box.getBottom(),
                        180f,
                        90f,
                        true,
                        d.fill(CardColor.PINE.primary));
                c.drawLine(
                        cx - r, cy, cx + r, cy, d.stroke(GOLD_BRIGHT, Math.max(1.5f, w * 0.018f)));
                c.drawLine(
                        cx, cy - r, cx, cy + r, d.stroke(GOLD_BRIGHT, Math.max(1.5f, w * 0.018f)));
                c.drawCircle(cx, cy, r, d.stroke(GOLD_BRIGHT, Math.max(2f, w * 0.025f)));
                c.drawCircle(cx, cy, r + 3f, d.stroke(0x887BE8DF, 1.2f));
                d.drawStarSparkle(c, cx, cy, r * 0.32f, r * 0.11f, PAPER_IVORY);
            }
            case WILD_WHEEL -> {
                float r = w * 0.245f;
                float wy = cy - h * 0.02f;
                try (PathBuilder pb = new PathBuilder()) {
                    pb.moveTo(cx - r * 0.55f, wy + r * 1.18f);
                    pb.lineTo(cx + r * 0.55f, wy + r * 1.18f);
                    pb.lineTo(cx + r * 0.24f, wy + r * 0.72f);
                    pb.lineTo(cx - r * 0.24f, wy + r * 0.72f);
                    pb.closePath();
                    try (Path stand = pb.build()) {
                        c.drawPath(stand, d.fill(GOLD_MID));
                    }
                }
                Rect box = Rect.makeXYWH(cx - r, wy - r, r * 2f, r * 2f);
                c.drawArc(
                        box.getLeft(),
                        box.getTop(),
                        box.getRight(),
                        box.getBottom(),
                        -90f,
                        90f,
                        true,
                        d.fill(CardColor.PINE.primary));
                c.drawArc(
                        box.getLeft(),
                        box.getTop(),
                        box.getRight(),
                        box.getBottom(),
                        0f,
                        90f,
                        true,
                        d.fill(CardColor.FROST.primary));
                c.drawArc(
                        box.getLeft(),
                        box.getTop(),
                        box.getRight(),
                        box.getBottom(),
                        90f,
                        90f,
                        true,
                        d.fill(CardColor.AMBER.primary));
                c.drawArc(
                        box.getLeft(),
                        box.getTop(),
                        box.getRight(),
                        box.getBottom(),
                        180f,
                        90f,
                        true,
                        d.fill(CardColor.CRIMSON.primary));
                c.drawCircle(cx, wy, r, d.stroke(GOLD_BRIGHT, Math.max(2.2f, w * 0.026f)));
                c.drawCircle(cx, wy, r * 0.24f, d.fill(PAPER_IVORY));
                c.drawCircle(cx, wy, r * 0.24f, d.stroke(GOLD_MID, 1.4f));
                try (PathBuilder pb = new PathBuilder()) {
                    pb.moveTo(cx, wy - r * 0.72f);
                    pb.lineTo(cx - r * 0.22f, wy - r * 1.24f);
                    pb.lineTo(cx + r * 0.22f, wy - r * 1.24f);
                    pb.closePath();
                    try (Path ptr = pb.build()) {
                        c.drawPath(ptr, d.fill(DIAMOND_GLINT));
                        c.drawPath(ptr, d.stroke(GOLD_MID, 1.1f));
                    }
                }
            }
            case WILD_STARTIDE -> {
                float r = w * 0.265f;
                d.drawGlowCircle(c, cx, cy, r * 1.15f, 0x3A7BE8DF, 0x007BE8DF);
                for (int arm = 0; arm < 2; arm++) {
                    float baseAng = arm * 180f;
                    try (PathBuilder pb = new PathBuilder()) {
                        for (int step = 0; step <= 26; step++) {
                            float t = step / 26f;
                            double ang = Math.toRadians(baseAng + t * 290f);
                            float rad = r * 0.14f + t * r * 0.88f;
                            float px = cx + (float) Math.cos(ang) * rad;
                            float py = cy + (float) Math.sin(ang) * rad;
                            if (step == 0) pb.moveTo(px, py);
                            else pb.lineTo(px, py);
                        }
                        try (Path swirl = pb.build()) {
                            c.drawPath(
                                    swirl,
                                    d.stroke(
                                            arm == 0 ? GOLD_BRIGHT : DIAMOND_ICE,
                                            Math.max(1.8f, w * 0.022f)));
                        }
                    }
                }
                d.drawStarSparkle(
                        c, cx - r * 0.72f, cy - r * 0.45f, r * 0.26f, r * 0.09f, GOLD_BRIGHT);
                d.drawStarSparkle(
                        c, cx + r * 0.70f, cy + r * 0.42f, r * 0.24f, r * 0.08f, DIAMOND_GLINT);
                d.drawStarSparkle(
                        c, cx + r * 0.45f, cy - r * 0.68f, r * 0.17f, r * 0.06f, PAPER_IVORY);
                d.drawStarSparkle(c, cx, cy, r * 0.28f, r * 0.10f, 0xFFFFF8D6);
            }
        }
    }

    /**
     * Draws one clockwise curved arc with a bold, tangent-aligned triangular arrowhead protruding
     * cleanly past the end of the arc (never swallowed by the arc stroke!).
     */
    private static void drawOrbitalArrow(
            Canvas c,
            StarlampDraw d,
            Rect arcBox,
            float cx,
            float cy,
            float r,
            float startDeg,
            float sweepDeg,
            float strokeW,
            float headLen,
            float headHalfW) {
        // Shorten arc slightly so the flat stroke butt stops right inside the arrowhead base
        float arcSweep = sweepDeg - 14f;
        // Soft shadow under arc
        c.save();
        c.translate(1.2f, 2.0f);
        c.drawArc(
                arcBox.getLeft(),
                arcBox.getTop(),
                arcBox.getRight(),
                arcBox.getBottom(),
                startDeg,
                arcSweep,
                false,
                d.stroke(0x44120A08, strokeW));
        c.restore();
        // Crisp ivory arc
        c.drawArc(
                arcBox.getLeft(),
                arcBox.getTop(),
                arcBox.getRight(),
                arcBox.getBottom(),
                startDeg,
                arcSweep,
                false,
                d.stroke(PAPER_IVORY, strokeW));

        // Exact tangent direction at the arrowhead tip (endDeg = startDeg + sweepDeg, clockwise =
        // +90 deg tangent)
        double endRad = Math.toRadians(startDeg + sweepDeg - 6f);
        float baseX = cx + (float) Math.cos(endRad) * r;
        float baseY = cy + (float) Math.sin(endRad) * r;
        // Tangent vector for increasing angle in screen coords (x = cos, y = sin -> dx = -sin, dy =
        // cos)
        float tx = -(float) Math.sin(endRad);
        float ty = (float) Math.cos(endRad);
        // Outward radial normal
        float nx = (float) Math.cos(endRad);
        float ny = (float) Math.sin(endRad);

        float tipX = baseX + tx * (headLen * 0.72f);
        float tipY = baseY + ty * (headLen * 0.72f);
        float backX = baseX - tx * (headLen * 0.38f);
        float backY = baseY - ty * (headLen * 0.38f);

        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(tipX, tipY);
            pb.lineTo(backX + nx * headHalfW, backY + ny * headHalfW);
            pb.lineTo(baseX - tx * (headLen * 0.14f), baseY - ty * (headLen * 0.14f));
            pb.lineTo(backX - nx * headHalfW, backY - ny * headHalfW);
            pb.closePath();
            try (Path head = pb.build()) {
                c.save();
                c.translate(1.2f, 2.0f);
                c.drawPath(head, d.fill(0x44120A08));
                c.restore();
                c.drawPath(head, d.fill(PAPER_IVORY));
            }
        }
    }
}

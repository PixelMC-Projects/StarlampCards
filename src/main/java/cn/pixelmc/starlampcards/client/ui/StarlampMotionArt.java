/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import static cn.pixelmc.starlampcards.client.ui.StarlampDraw.withAlpha;

import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.types.Rect;

/** Brass, enamel and starlight shared by the deal, handoff and winning card. */
public final class StarlampMotionArt {
    private StarlampMotionArt() {}

    static final int GOLD = 0xFFFFCD72;
    static final int LIGHT = 0xFFFFF4C9;
    static final int INK = 0xFF101D35;
    static final int ICE = 0xFFA7EEEB;
    private static final int[] ENAMEL = {0xFF354962, 0xFF183148, 0xFF102135, 0xFF142942};
    private static final int[] EMBER = {0xFF753C39, 0xFF522C37, 0xFF372236, 0xFF512B35};
    private static final float[] STOPS = {0, .24f, .78f, 1};

    public static float clamp(float t) {
        return Math.min(1, Math.max(0, t));
    }

    public static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public static float range(float t, float a, float b) {
        return clamp((t - a) / (b - a));
    }

    public static float smooth(float t, float a, float b) {
        float p = range(t, a, b);
        return p * p * (3 - 2 * p);
    }

    public static float out(float t) {
        float q = 1 - clamp(t);
        return 1 - q * q * q;
    }

    static float arc(float t) {
        return 4 * t * (1 - t);
    }

    static float sin(float angle) {
        return (float) Math.sin(angle);
    }

    static float cos(float angle) {
        return (float) Math.cos(angle);
    }

    static void star(Canvas c, StarlampDraw d, float x, float y, float r, float alpha, int col) {
        if (alpha <= .01f || r <= .1f) return;
        if (r < 1.6f) {
            c.drawCircle(x, y, r * .68f, d.fill(withAlpha(col, alpha)));
            return;
        }
        // Tapered strokes avoid creating a native path per speck of dust.
        c.drawLine(
                x - r * .79f,
                y,
                x + r * .79f,
                y,
                d.stroke(withAlpha(col, .93f * alpha), Math.max(.75f, r * .14f)));
        c.drawLine(x, y - r, x, y + r, d.stroke(withAlpha(col, alpha), Math.max(.75f, r * .16f)));
        c.drawCircle(x, y, r * .30f, d.fill(withAlpha(col, alpha)));
        c.drawCircle(x, y, r * .17f, d.fill(withAlpha(0xFFFFFFFF, alpha)));
    }

    static void flare(Canvas c, StarlampDraw d, float x, float y, float r, int tint, float alpha) {
        if (alpha <= .01f || r <= .1f) return;
        d.drawGlowCircle(c, x, y, r, withAlpha(tint, .42f * alpha), withAlpha(tint, 0));
        d.drawGlowCircle(c, x, y, r * .38f, withAlpha(tint, .8f * alpha), withAlpha(tint, 0));
        star(c, d, x, y, r * .36f, alpha, LIGHT);
    }

    static void ripple(
            Canvas c,
            StarlampDraw d,
            float x,
            float y,
            float p,
            float rx,
            float ry,
            int tint,
            float opacity) {
        if (p <= 0 || p >= 1) return;
        float alpha = opacity * (1 - smooth(p, .05f, 1)) * smooth(p, 0, .14f);
        float r = .16f + .84f * out(p);
        Rect bounds = Rect.makeXYWH(x - rx * r, y - ry * r, 2 * rx * r, 2 * ry * r);
        c.drawOval(bounds, d.stroke(withAlpha(tint, .14f * alpha), 5.8f));
        c.drawOval(bounds, d.stroke(withAlpha(tint, .87f * alpha), 1.3f));
    }

    /** A comet drawn on a quadratic path. Its tail shrinks into the destination, never pops off. */
    static void trail(
            Canvas c,
            StarlampDraw d,
            float x0,
            float y0,
            float mx,
            float my,
            float x1,
            float y1,
            float p,
            float radius,
            int tint,
            float alpha) {
        if (p <= 0 || p >= 1 || alpha <= .01f) return;
        float head = smooth(p, 0, .88f);
        float tail = smooth(p, .14f, 1);
        float px = x0, py = y0;
        float a = alpha * smooth(p, 0, .12f) * (1 - smooth(p, .78f, 1));
        for (int i = 0; i <= 12; i++) {
            float k = i / 12f, t = mix(tail, head, k), u = 1 - t;
            float x = u * u * x0 + 2 * t * u * mx + t * t * x1;
            float y = u * u * y0 + 2 * t * u * my + t * t * y1;
            if (i > 0) {
                c.drawLine(
                        px,
                        py,
                        x,
                        y,
                        d.stroke(withAlpha(tint, a * k * .17f), radius * .32f * k + .8f));
                c.drawLine(
                        px, py, x, y, d.stroke(withAlpha(LIGHT, a * k * .94f), .35f + k * 1.42f));
            }
            px = x;
            py = y;
        }
        flare(c, d, px, py, radius, tint, a);
    }

    private static void handoff(
            Canvas c, StarlampDraw d, float x, float y, float footer, float t, int ink) {
        if (t >= .94f || t < 0) return;
        ripple(c, d, x, y, range(t, 0, .63f), 135, 67, ink, .84f);
        ripple(c, d, x, y, range(t, .085f, .72f), 106, 52, ink, .55f);
        float travel = range(t, 0, .47f);
        trail(c, d, x, y, x - 74, y + 58, x, footer, travel, 34, ink, 1);
        trail(c, d, x, y, x + 53, y + 73, x, footer, range(t, .055f, .48f), 14, ink, .75f);
        // The starlight arrives at the fan and splits into two filaments.
        for (int side = -1; side <= 1; side += 2) {
            trail(
                    c,
                    d,
                    x,
                    footer,
                    x + side * 125,
                    footer - 12,
                    x + side * 256,
                    footer + 16,
                    range(t, .285f, .775f),
                    18,
                    ink,
                    .92f);
            for (int i = 0; i < 12; i++) {
                float u = range(t, .29f + i * .016f, .61f + i * .029f);
                if (u <= 0 || u >= 1) continue;
                float f = arc(u);
                star(
                        c,
                        d,
                        x + side * (14 + i * 17 + u * 37),
                        footer + 8 - u * (18 + i % 4 * 11) + i % 3 * 4,
                        (1.5f + i % 4 * .77f) * f,
                        f * .9f,
                        i % 3 == 0 ? ICE : LIGHT);
            }
        }
    }

    public static void fanCaption(
            Canvas c, StarlampDraw d, int w, int h, StarlampCard card, String index, float alpha) {
        if (alpha < .05f) return;
        int a = card.isWild() ? GOLD : card.color().light;
        // Reserve the lower edge for the full width of a wheel-scrolled fan.
        float x = w - 96, y = h - 290;
        d.fillChamfered(c, x - 69, y - 34, 138, 68, 12, withAlpha(INK, alpha * .93f));
        d.strokeChamfered(c, x - 69, y - 34, 138, 68, 12, withAlpha(a, .8f * alpha), 1);
        star(c, d, x - 53, y - 17, 4, alpha, a);
        d.drawTextCentered(
                c, card.displayName(), x + 3, y - 16, 13, true, false, withAlpha(LIGHT, alpha));
        c.drawLine(x - 56, y - 3, x + 56, y - 3, d.stroke(withAlpha(a, .32f * alpha), .8f));
        d.drawTextCentered(c, index, x - 34, y + 14, 12, true, false, withAlpha(a, alpha));
        d.drawTextCentered(
                c, "滚轮翻看", x + 29, y + 14, 12, false, false, withAlpha(0xFFE6F2FF, alpha));
    }

    /** Only the local viewer can see the legal-card count and these gilt tabs. */
    public static void cardTip(Canvas c, StarlampDraw d, float strength, float wave) {
        if (strength < .01f) return;
        float a = clamp(strength);
        d.strokeRRect(c, -53, -75, 106, 150, 6.4f, withAlpha(GOLD, a * .87f), 2.2f);
        c.drawLine(-47, -75, 45, -75, d.stroke(withAlpha(LIGHT, a), 1.45f));
        // Left of centre: still visible under the next card in a tightly fanned hand.
        float x = -31, y = -75;
        c.save();
        c.translate(x, y);
        c.rotate(45);
        d.fillRRect(c, -6.7f, -6.7f, 13.4f, 13.4f, 2, withAlpha(INK, a * .98f));
        d.strokeRRect(c, -6.7f, -6.7f, 13.4f, 13.4f, 2, withAlpha(GOLD, a), 1.1f);
        c.restore();
        star(c, d, x, y, 5f, a, LIGHT);
        if (wave > .01f) flare(c, d, x, y, 17, GOLD, wave);
    }

    /** A single expanding nameplate. The star remains visible after the headline contracts. */
    public static void turn(
            Canvas c,
            StarlampDraw d,
            int w,
            int h,
            StarlampTurnSignal signal,
            CardColor suit,
            boolean reduced,
            float opacity,
            StarlampTableProjection projection) {
        if (!signal.active() || opacity <= .01f) return;
        float t = signal.age();
        float x = w * .5f;
        float beat = signal.accentTime();
        boolean debt = signal.penalty() > 0;
        int ink = debt ? 0xFFFF9D78 : GOLD;
        if (!reduced && t < .95f) handoff(c, d, x, projection.pileY(h), h - 202, t, ink);
        float bloom = signal.expansion(reduced);
        float pulse = reduced ? 0 : 1 - smooth(beat, .08f, .85f);
        float reveal = reduced ? 1 : out(range(t, .025f, .32f));
        if (reveal <= 0) return;
        float y = mix(h - 270, projection.lampY(h), bloom) + 10 * (1 - reveal);
        float half = mix(debt ? 132 : 117, debt ? 143 : 127, bloom);
        float ht = mix(19, 29, bloom);
        float light = reduced ? .84f : .82f + .13f * cos(t * 2.6f) + .16f * pulse;
        float size = .94f + .06f * reveal;
        c.save();
        c.translate(x, y);
        c.scale(size, size);
        int layer =
                StarlampDraw.saveLayerAlpha(
                        c, Rect.makeXYWH(-242, -58, 484, 116), reveal * opacity);
        for (int side = -1; side <= 1; side += 2) {
            float len = (38 + 61 * bloom) * reveal;
            float a = half - 3, b = half + len;
            c.save();
            c.scale(side, 1);
            c.drawLine(a, 1.1f, b, 1.1f, d.stroke(0x720C192C, 2.4f));
            c.drawLine(a, 0, b, 0, d.stroke(withAlpha(ink, light), 1.15f));
            c.drawLine(a + 1, 4, b - 11, 4, d.stroke(withAlpha(ink, light * .55f), .8f));
            d.fillChamfered(c, b - 13, -2.3f, 4.6f, 4.6f, 2.3f, withAlpha(ink, light));
            star(c, d, b, 0, 5.6f + bloom * 2, light, LIGHT);
            if (pulse > 0) flare(c, d, mix(b, a, pulse), 0, 15, ink, pulse);
            c.restore();
        }
        // Double bevel, dark underside and a warm rim. No backdrop capture in the turn path.
        d.fillChamfered(c, -half - 1, -ht + 1, half * 2 + 2, ht * 2 + 3, ht * .64f, 0x78091420);
        d.fillLinearChamfered(
                c,
                -half,
                -ht,
                half * 2,
                ht * 2,
                ht * .64f,
                0,
                -ht,
                0,
                ht,
                debt ? EMBER : ENAMEL,
                STOPS);
        d.strokeChamfered(c, -half, -ht, half * 2, ht * 2, ht * .64f, withAlpha(ink, .92f), 1.25f);
        d.strokeChamfered(
                c,
                -half + 3,
                -ht + 3,
                half * 2 - 6,
                ht * 2 - 6,
                ht * .57f,
                withAlpha(ink, .29f),
                .8f);
        float emblem = -half + 22 + 8 * bloom;
        float r = 11 + 7 * bloom;
        c.drawCircle(emblem, 0, r, d.fill(0xFF0F2036));
        c.drawCircle(emblem, 0, r - .35f, d.stroke(withAlpha(ink, .72f), 1));
        c.save();
        c.translate(emblem, 0);
        if (!reduced) c.rotate(95 * (1 - reveal) + 12 * bloom);
        d.drawCompassEmblem(c, 0, 0, r * .89f, LIGHT, ink);
        c.restore();
        if (pulse > 0) flare(c, d, emblem, 0, r * 2, ink, pulse * .8f);
        // Keep a single live title through the contraction. One font size and a continuous
        // transform avoid extra glyph runs and blank frames at the crossover.
        float detail = 1 - smooth(bloom, 0, .32f);
        c.save();
        c.translate(mix(debt ? -48 : -41, 0, bloom), -.5f);
        float titleScale = mix(.55f, 1, bloom);
        c.scale(titleScale, titleScale);
        d.drawTextCentered(c, signal.title(), 0, 0, 28, true, false, LIGHT);
        c.restore();
        if (detail > .002f) {
            c.drawLine(0, -6, 0, 6, d.stroke(withAlpha(ink, detail * .44f), 1));
            d.drawTextCentered(
                    c,
                    signal.caption(),
                    debt ? 48 : 42,
                    0,
                    14,
                    true,
                    false,
                    withAlpha(0xFFE5EDF3, detail));
        }
        // A separate active-suit jewel stays in place through the morph.
        int color = suit == null || !suit.isSuit() ? INK : suit.primary;
        float gemX = half - (22 + 7 * bloom);
        c.save();
        c.translate(gemX, 0);
        c.rotate(45);
        float gem = 4.8f + 2 * bloom;
        d.fillRRect(c, -gem, -gem, gem * 2, gem * 2, 1.5f, color);
        d.strokeRRect(c, -gem, -gem, gem * 2, gem * 2, 1.5f, 0xE5FFF4D8, 1);
        c.restore();
        if (!reduced && beat < 1f) {
            float k = range(beat, .12f, .88f);
            if (k > 0 && k < 1)
                flare(c, d, mix(-half * .7f, half * .7f, k), -ht, 16, ink, arc(k) * .9f);
        }
        c.restoreToCount(layer);
        c.restore();
    }
}

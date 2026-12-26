/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import static cn.pixelmc.starlampcards.client.ui.StarlampDraw.withAlpha;
import static cn.pixelmc.starlampcards.client.ui.StarlampMotionArt.*;

import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.ResultEntry;
import cn.pixelmc.starlampcards.game.StarlampCard;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.types.Rect;

/** Connect the final discard, the champion's portrait and the actual card in the folio. */
public final class StarlampFinale {
    private StarlampFinale() {}

    private static final float TAU = (float) (Math.PI * 2);

    public static void render(
            Canvas c,
            StarlampDraw d,
            int w,
            int h,
            float scale,
            float t,
            StarlampCard last,
            ResultEntry winner) {
        if (t >= 2.48f || t < .12f) return;
        float x = w * .5f, y = h * .5f;
        float pile = h * .422f;
        float rise = out(range(t, .19f, .72f));
        float glide = smooth(t, .78f, 1.41f);
        float destX =
                x
                        + scale
                                * (StarlampFolioRenderer.championX()
                                        - StarlampFolioRenderer.FOLIO_W * .5f);
        float destY =
                y
                        + scale
                                * (StarlampFolioRenderer.championY()
                                        - StarlampFolioRenderer.FOLIO_H * .5f);
        float cardX = destX + 43 * scale, cardY = destY + 5 * scale;
        float cx = mix(x, cardX, glide) + arc(glide) * 16;
        float cy = mix(pile - rise * 23, cardY, glide) - 46 * arc(glide);
        int light = last.color().isSuit() ? last.color().light : ICE;
        float flare = smooth(t, .17f, .38f) * (1 - smooth(t, .80f, 1.39f));
        if (t < 1.32f) {
            d.drawGlowCircle(c, cx, cy, 192, withAlpha(light, .28f * flare), withAlpha(light, 0));
            ripple(c, d, x, pile, range(t, .14f, .82f), 257, 132, GOLD, .86f);
            ripple(c, d, x, pile, range(t, .24f, .93f), 228, 118, light, .72f);
            for (int i = 0; i < 16; i++) {
                float a = i * TAU / 16 + t * .64f;
                float k = range(t, .15f + i % 3 * .05f, 1.03f + i % 5 * .052f);
                float p = arc(k);
                float r = (i % 2 == 1 ? 173 : 245) * out(k);
                star(
                        c,
                        d,
                        x + cos(a) * r,
                        pile + sin(a) * r * .58f - 46 * k,
                        (i % 3 + 2) * p,
                        p,
                        i % 2 == 1 ? LIGHT : light);
            }
        }
        for (int j = -1; j <= 1; j += 2) {
            float p = range(t, .42f + (j + 1) * .105f, 1.56f + (j + 1) * .094f);
            trail(
                    c,
                    d,
                    x + j * 42,
                    pile,
                    x + j * 202,
                    y - 245,
                    destX,
                    destY,
                    p,
                    25,
                    j > 0 ? GOLD : light,
                    .92f);
        }
        if (t < 1.6f) {
            float appear = smooth(t, .17f, .33f) * (1 - smooth(t, 1.34f, 1.56f));
            float turn = smooth(t, .26f, .82f);
            float facing = cos(turn * TAU);
            float size = mix(.75f + .48f * rise, 44 / 104f * scale, glide);
            c.save();
            c.translate(cx, cy);
            c.rotate(mix(-6 + rise * 6, 17, glide) - 10 * arc(turn));
            c.scale(size * Math.max(.04f, Math.abs(facing)), size * mix(.58f, 1, rise));
            int layer = StarlampDraw.saveLayerAlpha(c, Rect.makeXYWH(-88, -112, 176, 224), appear);
            if (facing >= 0) StarlampCardArt.drawCard(c, d, last, -52, -74, 104, 148, true, false);
            else StarlampCardArt.drawCardBack(c, d, -52, -74, 104, 148);
            if (turn > .62f && glide < .96f)
                flare(c, d, 50, -68, 24, GOLD, arc(range(t, .61f, 1.32f)));
            c.restoreToCount(layer);
            c.restore();
        }
        // The small orbital star becomes the rivet at the top of the champion frame.
        if (t > .53f && t < 1.56f) {
            float p = smooth(t, .59f, 1.38f), a = p * TAU * .73f;
            float midX = mix(x, destX, p) - sin(a) * 79 * arc(p);
            float midY = mix(y + 94, destY, p) - 49 * arc(p);
            float r = mix(20, 34 * scale, p);
            float alpha = smooth(t, .59f, .79f) * (1 - smooth(t, 1.395f, 1.55f));
            int layer =
                    StarlampDraw.saveLayerAlpha(
                            c,
                            Rect.makeXYWH(midX - r - 12, midY - r - 12, r * 2 + 24, r * 2 + 24),
                            alpha);
            c.drawCircle(midX, midY, r + 3, d.fill(INK));
            StarlampOverlayRenderer.drawPixelAvatarCircle(
                    c, d, midX, midY, r, winner.avatar(), winner.skinHead());
            c.drawCircle(midX, midY, r + 2, d.stroke(LIGHT, 1.45f));
            c.restoreToCount(layer);
        }
        if (t > 1.18f) {
            float p = range(t, 1.18f, 2.31f);
            ripple(c, d, destX, destY, p, 92 * scale, 92 * scale, GOLD, .82f);
            flare(c, d, destX, destY - 37 * scale, 38 * scale, GOLD, arc(p));
            for (int i = 0; i < 10; i++) {
                float k = range(t, 1.29f + .024f * i, 2.025f + .046f * i);
                float a = i * TAU / 10 + .41f * k;
                float r = scale * (39 + 53 * out(k));
                star(
                        c,
                        d,
                        destX + cos(a) * r,
                        destY + sin(a) * r - 8 * k,
                        arc(k) * 3.1f,
                        arc(k),
                        LIGHT);
            }
        }
    }
}

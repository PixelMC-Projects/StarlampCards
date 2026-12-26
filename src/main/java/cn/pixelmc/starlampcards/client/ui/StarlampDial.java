/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import static cn.pixelmc.starlampcards.client.ui.StarlampDraw.withAlpha;
import static cn.pixelmc.starlampcards.client.ui.StarlampMotionArt.*;

import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.MatchPhase;
import cn.pixelmc.starlampcards.network.TableSnapshot;

import io.github.humbleui.skija.Canvas;

import java.util.Arrays;
import java.util.List;

/** One clock for the ratchet, the pointer, the rim and the end-of-spin throw. */
public final class StarlampDial {
    private static final CardColor[] SUITS = {
        CardColor.AMBER, CardColor.FROST, CardColor.CRIMSON, CardColor.PINE
    };
    private static final float RAD = (float) (Math.PI / 180);
    private static final float LOCK = .88f;
    private final int[] counts = new int[4];
    private final String[] labels = new String[4];
    private List<StarlampCard> lastHand;
    private boolean spinning, tide, danger;
    private float time, landed = 5, angle;
    private int relative, sector, bucket;
    private float lastTick, ratchet;
    private String result;
    private int tint;

    public static CardColor suit(int sector) {
        return SUITS[sector];
    }

    public void countHand(List<StarlampCard> hand) {
        if (lastHand == hand) return;
        lastHand = hand;
        Arrays.fill(counts, 0);
        for (StarlampCard card : hand) {
            for (int i = 0; i < 4; i++) if (card.color() == suit(i)) counts[i]++;
        }
        for (int i = 0; i < 4; i++) labels[i] = counts[i] + " 张";
    }

    public String[] labels() {
        return labels;
    }

    public static float colorScale(float open) {
        return .62f + .38f * StarlampOverlayRenderer.easeOutBack(open);
    }

    public static int hit(float x, float y, float open, float[] hover) {
        if (open < .02f) return -1;
        float r = (float) Math.hypot(x, y) / colorScale(open);
        double a = (Math.toDegrees(Math.atan2(y, x)) + 450) % 360;
        int i = (int) (a / 90);
        if (i < 0 || i > 3 || a % 90 < 2.5 || a % 90 > 87.5 || r < 29) return -1;
        float f = StarlampOverlayRenderer.easeOutBack(hover[i]);
        float mid = (i * 90 - 45) * RAD;
        float dx = x / colorScale(open) - cos(mid) * (2.5f + 6 * f);
        float dy = y / colorScale(open) - sin(mid) * (2.5f + 6 * f);
        if (Math.hypot(dx, dy) > 114 + 8.5f * f) return -1;
        double local = (Math.toDegrees(Math.atan2(dy, dx)) + 450) % 360 - i * 90;
        return local >= 2.5 && local <= 87.5 ? i : -1;
    }

    /** The acceleration and peak speed are shared by every outcome. Steering is confined
     * to the coast. Quantisation or chat events cannot move the landing mark. */
    public static float rotation(
            boolean tide,
            int sector,
            boolean danger,
            int round,
            int seat,
            float time,
            boolean reduced) {
        float u = range(time, .12f, LOCK);
        float base = tide ? 1530 : 1440;
        float offset;
        if (tide) {
            float jitter = Math.floorMod(round * 47 + seat * 19, 31) - 15;
            offset = (danger ? 90 : -90) + jitter;
        } else {
            offset = -(90 * sector + 45);
            if (offset < -180) offset += 360;
        }
        if (reduced) return u < 1 ? 0 : base + offset;
        float split = .34f;
        float v = u < split ? u / split : (1 - u) / (1 - split);
        float p = u < split ? split * v * v * v : 1 - (1 - split) * v * v * v;
        return base * p + offset * smooth(u, .305f, .725f);
    }

    /** Returns zero between clicks. Missed studs are never replayed after a frame hitch. */
    public float update(TableSnapshot snap, long elapsedMs, float dt, boolean reduced) {
        MatchPhase phase = snap.phase();
        boolean wheel = phase == MatchPhase.WHEEL_SPIN;
        boolean star = phase == MatchPhase.STARTIDE_SPIN;
        if (!wheel && !star) {
            if (phase == MatchPhase.LOBBY
                    || phase == MatchPhase.FINISHED
                    || phase == MatchPhase.PLAYING_TURN) {
                spinning = false;
                landed = 5;
            } else if (spinning) {
                spinning = false;
                landed = 0;
                time = 1;
                angle =
                        rotation(
                                tide,
                                sector,
                                danger,
                                snap.totalRounds(),
                                snap.activeSeat(),
                                1,
                                reduced);
            } else landed += dt;
            ratchet = 0;
            return 0;
        }
        if (!spinning || tide != star) {
            spinning = true;
            tide = star;
            sector = Math.max(0, Math.min(3, snap.wheelTargetSector()));
            danger = snap.starTideOutcomeDanger();
            relative = Math.floorMod(snap.activeSeat() - snap.viewerSeat(), 4);
            int n = StarlampMatchEngine.WHEEL_SECTORS[sector];
            result = tide ? (danger ? "星潮命中  +4" : "星潮安全") : n == 0 ? "+0  跳过" : "+" + n + "  跳过";
            tint = tide ? (danger ? 0xFFFF9274 : ICE) : n == 0 ? ICE : n >= 4 ? 0xFFFFAE76 : GOLD;
            bucket = 0;
            lastTick = -1;
            ratchet = 0;
            landed = 5;
            time = 0;
        }
        time = Math.max(time, clamp(elapsedMs / Math.max(800f, snap.phaseTotalTicks() * 50f)));
        angle =
                rotation(
                        star, sector, danger, snap.totalRounds(), snap.activeSeat(), time, reduced);
        ratchet = Math.max(0, ratchet - dt * 12);
        float step = star ? 60 : 45;
        int notch = (int) (angle / step);
        if (notch == bucket || reduced || time >= LOCK) return 0;
        bucket = notch;
        if ((time - lastTick) * snap.phaseTotalTicks() < 1.2f) return 0;
        ratchet = 1;
        lastTick = time;
        return .91f + .21f * (1 - smooth(time, .32f, .86f));
    }

    public boolean delivering() {
        return !spinning && landed < .78f;
    }

    public float angle() {
        return angle;
    }

    public float pawl() {
        return ratchet;
    }

    public void render(Canvas c, StarlampDraw d, int w, int h, boolean reduced) {
        if (!spinning && landed >= .79f) return;
        float x = w * .5f, y = h * .43f;
        if (spinning) {
            float alpha = smooth(time, .025f, .12f);
            float r = 140;
            int col = tide ? ICE : GOLD;
            float track = range(time, .12f, LOCK);
            if (alpha > .01f) {
                c.drawCircle(x, y, r, d.stroke(withAlpha(INK, alpha * .56f), 3.6f));
                c.drawArc(
                        x - r,
                        y - r,
                        x + r,
                        y + r,
                        -90,
                        360 * track,
                        false,
                        d.stroke(withAlpha(col, alpha * .9f), 1.8f));
                for (int i = 0; i < 32; i++) {
                    float t = i / 32f, a = (t * 360 - 90) * RAD;
                    float u = cos(a), v = sin(a), end = i % 4 == 0 ? 148 : 143;
                    c.drawLine(
                            x + u * 136,
                            y + v * 136,
                            x + u * end,
                            y + v * end,
                            d.stroke(withAlpha(col, alpha * (t <= track ? .94f : .36f)), 1.4f));
                }
                if (!reduced) {
                    float rad = (track * 360 - 90) * RAD;
                    flare(c, d, x + r * cos(rad), y + r * sin(rad), 18, col, alpha);
                    float orbit = (angle - 90) * RAD;
                    for (int j = 0; j < 2; j++) {
                        float a = orbit + j * (float) Math.PI;
                        star(c, d, x + cos(a) * 133, y + sin(a) * 133, 5.4f, alpha, LIGHT);
                    }
                }
            }
        }
        if (time < LOCK) return;
        float show = spinning ? smooth(time, LOCK, .946f) : 1;
        float p = reduced || spinning ? 0 : smooth(landed, .04f, .64f);
        float endX =
                switch (relative) {
                    case 1 -> w * .255f;
                    case 3 -> w * .745f;
                    default -> x;
                };
        float endY =
                switch (relative) {
                    case 1, 3 -> h * .445f + 43;
                    case 2 -> h * .245f + 45;
                    default -> h - 300;
                };
        float startY = y + 166;
        float px = mix(x, endX, p), py = mix(startY, endY, p) - arc(p) * (relative == 0 ? 27 : 58);
        float alpha = spinning ? show : 1 - smooth(landed, .54f, .79f);
        if (!reduced) {
            float flash = spinning ? range(time, LOCK, 1) : 1;
            ripple(c, d, x, y, flash, 173, 173, tint, .8f);
            if (spinning) {
                float a = tide ? (angle - 90) * RAD : -90 * RAD;
                flare(c, d, x + cos(a) * 103, y + sin(a) * 103, 36, tint, arc(flash));
                float start = tide ? (danger ? 0 : -180) : -135;
                c.drawArc(
                        x - 110,
                        y - 110,
                        x + 110,
                        y + 110,
                        start + 3,
                        tide ? 174 : 84,
                        false,
                        d.stroke(withAlpha(LIGHT, show), 3.1f));
            }
            if (!spinning) {
                trail(
                        c,
                        d,
                        x,
                        startY,
                        (x + endX) * .5f,
                        (startY + endY) * .5f - 85,
                        endX,
                        endY,
                        range(landed, 0, .70f),
                        19,
                        tint,
                        alpha);
                ripple(c, d, endX, endY, range(landed, .42f, .79f), 96, 36, tint, .78f);
            }
        }
        plate(c, d, px, py, result, tint, alpha, 1 - .14f * p);
    }

    public static void plate(
            Canvas c,
            StarlampDraw d,
            float x,
            float y,
            String text,
            int tint,
            float alpha,
            float scale) {
        if (alpha < .01f) return;
        c.save();
        c.translate(x, y);
        c.scale(scale, scale);
        float half = 24 + .5f * d.measureText(text, 16, true, false);
        d.fillChamfered(c, -half, -17, 2 * half, 34, 11, withAlpha(INK, .95f * alpha));
        d.strokeChamfered(c, -half, -17, 2 * half, 34, 11, withAlpha(tint, .96f * alpha), 1.2f);
        d.drawTextCentered(c, text, 0, 0, 16, true, false, withAlpha(LIGHT, alpha));
        star(c, d, -half + 12, 0, 4, alpha, tint);
        star(c, d, half - 12, 0, 4, alpha, tint);
        c.restore();
    }
}

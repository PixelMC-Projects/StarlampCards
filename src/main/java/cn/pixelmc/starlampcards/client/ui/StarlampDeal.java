/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import static cn.pixelmc.starlampcards.client.ui.StarlampDraw.withAlpha;
import static cn.pixelmc.starlampcards.client.ui.StarlampMotionArt.*;

import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.AvatarKind;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.CompassSeat;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.LobbySeat;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.LobbyAnimState;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.HudAnimState;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.HudState;
import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.MatchPhase;

import java.util.List;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.types.Rect;

/** Opening choreography, in seconds from the server deal. No decision is made by the animation. */
public final class StarlampDeal {
    public static final float FIRST_CARD = .54f;
    public static final float INTERVAL = .185f;
    public static final float FLIGHT = .53f;
    public static final float FLIP = 2.28f;
    public static final float LAND = 2.92f;
    private static final float TAU = (float) (2 * Math.PI);

    /** Exercise the text, glass, card and light pipelines on a small private target at load.
     * No network, live player data, deal, RNG, or sounds are involved. */
    public static void warmUp(Canvas c, StarlampDraw d, StarlampGlass glass, float pixelScale) {
        var host =
                new LobbySeat("01", "主位", true, true, false, AvatarKind.PLAYER_RABBIT, "星灯", "房主");
        var guest = new LobbySeat("02", "客位", true, false, true, AvatarKind.AI_OWL, "夜枭", "AI");
        // Exercise translucent slots, empty seats and a skin-backed face too. These use
        // different GPU programs from a settled table of only illustrated avatars.
        var empty = new LobbySeat("03", "空席", false, false, false, AvatarKind.AI_FOX, "", "");
        StarlampFolioRenderer.renderModalBackdrop(c, glass, 1316, 740, .18f);
        try (var tile = Surface.makeRasterN32Premul(8, 8)) {
            tile.getCanvas().clear(ICE);
            try (var face = tile.makeImageSnapshot()) {
                var skin =
                        new LobbySeat(
                                "04",
                                "客位",
                                true,
                                false,
                                false,
                                AvatarKind.PLAYER_CLOUD,
                                face,
                                "Player",
                                "牌友");
                var animated =
                        new LobbyAnimState(
                                true,
                                .43f,
                                0,
                                0,
                                0,
                                new float[4],
                                new float[] {.2f, .3f, 1, .2f},
                                new LobbySeat[4],
                                .03f);
                c.save();
                c.translate(658, 370);
                c.scale(pixelScale, pixelScale);
                StarlampFolioRenderer.renderLobbyFolio(
                        c, d, glass, -440, -260, List.of(host, guest, empty, skin), animated);
                c.restore();
            }
        }
        var suit = StarlampCard.CardColor.CRIMSON;
        var card = StarlampCard.number(suit, 7);
        var seats =
                List.of(
                        new CompassSeat(0, host.name(), false, host.avatar(), null, 7, true, ""),
                        new CompassSeat(1, guest.name(), true, guest.avatar(), null, 7, false, ""));
        var state =
                new HudState(
                        seats,
                        List.of(card),
                        new boolean[] {true},
                        0,
                        suit,
                        false,
                        0,
                        false,
                        "",
                        false,
                        -1);
        var anim = HudAnimState.settled(state);
        StarlampOverlayRenderer.renderInGameHud(c, d, glass, 1316, 740, state, anim, 1.82f);
        var signal = new StarlampTurnSignal();
        signal.update(MatchPhase.PLAYING_TURN, 1, 0, 0, state.playableMask(), 0, 0);
        signal.update(MatchPhase.PLAYING_TURN, 1, 0, 0, state.playableMask(), 0, .41);
        StarlampMotionArt.turn(
                c, d, 1316, 740, signal, suit, false, 1, new StarlampTableProjection());
        c.save();
        c.translate(812, 612);
        c.rotate(12);
        d.handImages.draw(c, d, card, true);
        c.restore();
    }

    private StarlampDeal() {}

    public static float card(float sec, int slot) {
        float start = FIRST_CARD + INTERVAL * slot;
        return range(sec, start, start + FLIGHT);
    }

    /** One rim of the compass holds the starlight while the other falls into place. */
    static void compass(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            int w,
            int h,
            HudState s,
            HudAnimState a,
            float sec) {
        float x = w * .5f, y = h * .4f;
        float ignite = out(range(sec, .09f, .52f));
        float home = smooth(sec, 2.18f, 2.96f);
        float cx = mix(x, 94, home), cy = mix(y, 94, home) - arc(home) * 52;
        float scale = (.72f + .57f * ignite - .29f * home);
        float light = smooth(sec, .16f, .55f) * (1 - smooth(sec, 2.15f, 2.64f));
        float focus = smooth(sec, 1.60f, 1.91f);
        float settle = range(sec, 1.55f, 2.22f);
        if (sec < 2.87f) {
            table(c, d, x, y, sec, light);
            if (home > 0)
                trail(c, d, x, y, x * .64f, 72, 94, 94, range(sec, 2.16f, 2.96f), 29, GOLD, .86f);
            if (light > .01f) {
                c.save();
                c.translate(x, y);
                c.scale(scale, scale);
                c.drawCircle(0, 0, 80, d.fill(withAlpha(INK, .8f * light)));
                c.drawCircle(0, 0, 80, d.stroke(withAlpha(GOLD, .84f * light), 1.5f));
                c.drawCircle(0, 0, 85, d.stroke(withAlpha(GOLD, .35f * light), .8f));
                c.rotate(-16 * (1 - ignite) + 5 * sec);
                for (int i = 0; i < 48; i++) {
                    boolean major = (i % 6) == 0;
                    c.drawLine(
                            0,
                            -82,
                            0,
                            major ? -89 : -85,
                            d.stroke(
                                    withAlpha(major ? LIGHT : GOLD, light * (major ? .92f : .54f)),
                                    major ? 1.5f : .9f));
                    if (major) star(c, d, 0, -95, 4.7f, light, LIGHT);
                    c.rotate(7.5f);
                }
                c.restore();
            }
            if (settle > 0 && settle < 1) ripple(c, d, x, y, settle, 186, 186, GOLD, .85f);
        }
        if (ignite > 0) {
            c.save();
            c.translate(cx, cy);
            c.scale(scale, scale);
            int layer = StarlampDraw.saveLayerAlpha(c, Rect.makeXYWH(-103, -103, 206, 206), ignite);
            StarlampOverlayRenderer.drawTurnCompass(c, d, glass, 0, 0, s, a);
            if (light > .001f) {
                float rad = a.compassRingAngleDeg() * TAU / 360;
                float u = cos(rad), v = sin(rad);
                c.drawLine(
                        u * 26,
                        v * 26,
                        u * 36,
                        v * 36,
                        d.stroke(withAlpha(GOLD, .93f * light), 1.75f));
                flare(c, d, u * 78, v * 78, 15 + 11 * focus, GOLD, light);
            }
            c.restoreToCount(layer);
            c.restore();
        }
        if (sec < 2.8f) {
            int first = 0;
            for (int i = 0; i < s.seats().size(); i++) if (s.seats().get(i).activeTurn()) first = i;
            String who = s.seats().isEmpty() ? "" : first == 0 ? "你" : s.seats().get(first).name();
            float txt = smooth(sec, .31f, .60f) * (1 - smooth(sec, 2.28f, 2.77f));
            if (txt > .005f) {
                float bar = y + 161 - 5 * txt;
                float half = 104f;
                d.fillChamfered(
                        c, x - half, bar - 18, half * 2, 36, 13, withAlpha(INK, .88f * txt));
                d.strokeChamfered(
                        c, x - half, bar - 18, half * 2, 36, 13, withAlpha(GOLD, .7f * txt), 1);
                star(c, d, x - half + 15, bar, 4, txt, GOLD);
                star(c, d, x + half - 15, bar, 4, txt, GOLD);
                String name = who + " 先手";
                float width = d.measureText(name, 17, true, false);
                float small = Math.min(1, 157 / Math.max(1, width));
                float t = smooth(sec, 1.44f, 1.77f);
                if (t < 1)
                    d.drawTextCentered(
                            c,
                            "星 灯 轮 转",
                            x,
                            bar - t * 9,
                            16,
                            true,
                            false,
                            withAlpha(LIGHT, txt * (1 - t)));
                if (t > 0)
                    d.drawTextCentered(
                            c,
                            name,
                            x,
                            bar + (1 - t) * 9,
                            17 * small,
                            true,
                            false,
                            withAlpha(LIGHT, txt * t));
            }
        }
        if (sec > 2.6f) ripple(c, d, x, y, range(sec, 2.77f, 3.1f), 118, 55, GOLD, .68f);
    }

    private static void table(Canvas c, StarlampDraw d, float x, float y, float t, float light) {
        if (t < .74f) flare(c, d, x, y, 84, GOLD, arc(range(t, .01f, .68f)));
        if (t < 1.1f) {
            ripple(c, d, x, y, range(t, .05f, .94f), 307, 164, GOLD, .88f);
            ripple(c, d, x, y, range(t, .13f, .99f), 289, 157, ICE, .45f);
        }
        if (light < .01f) return;
        float spread = out(range(t, .14f, .8f));
        // Write the eight sides in sequence and light each brass rivet as the trace arrives.
        for (int i = 0; i < 8; i++) {
            float a = TAU * ((i + .5f) / 8), b = a + TAU / 8;
            float k = range(t, .18f + .07f * i, .38f + .07f * i);
            if (k <= 0) continue;
            float x0 = x + cos(a) * 326 * spread, y0 = y + sin(a) * 173 * spread;
            float x1 = x + cos(b) * 326 * spread, y1 = y + sin(b) * 173 * spread;
            float u = out(k), px = mix(x0, x1, u), py = mix(y0, y1, u);
            c.drawLine(x0, y0, px, py, d.stroke(withAlpha(GOLD, .50f * light), 1.15f));
            c.drawLine(x0, y0 + 4, px, py + 4, d.stroke(withAlpha(LIGHT, .19f * light), .95f));
            flare(c, d, px, py, 11 + arc(k) * 19, GOLD, light * .9f);
            float q = range(t, .15f + i * .036f, 1.04f + i * .047f);
            if (q > 0 && q < 1)
                trail(
                        c,
                        d,
                        x,
                        y,
                        x + (x0 - x) * .28f - 72,
                        y + (y0 - y) * .56f,
                        x0,
                        y0,
                        q,
                        15,
                        ICE,
                        light * .75f);
        }
    }
}

/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;
import cn.pixelmc.starlampcards.game.StarlampCard.CardKind;

import io.github.humbleui.skija.*;
import io.github.humbleui.skija.impl.Library;
import io.github.humbleui.types.Rect;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Offline Skija visual verification suite for Starlamp Cards (星灯纸牌). Captures real 1/4-res
 * Gaussian-blurred backdrops into {@link StarlampGlass} so offline PNG previews reproduce the exact
 * live GPU frosted-glass optics:
 *
 * <ol>
 *   <li>Complete Winter-Station card gallery (always bright, zero unplayable dim)
 *   <li>Live 2D In-Game HUD over bright unblurred tabletop (all HUD widgets + ZERO gameplay dim!)
 *   <li>Dynamic 2-player & 3-player frosted turn compasses + drag-to-play frosted pill
 *   <li>All 3 black-card floating dials (焕色罗盘 / 黄铜大转盘 / 星潮 50/50 判定盘)
 *   <li>HUB Winter Station frosted Lobby Folio (host, <2-player disabled host, and non-host guest)
 *   <li>HUB Winter Station frosted Match Result Chronicle Folio
 * </ol>
 */
public final class NativeStarlampUiChecks {
    private static final int W = 1600;
    private static final int H = 900;

    public static void main(String[] args) throws Exception {
        Library.load();
        Path outDir =
                Path.of(args.length > 0 ? args[0] : "build/starlamp-ui-previews")
                        .toAbsolutePath()
                        .normalize();
        Files.createDirectories(outDir);

        String bgProp = System.getProperty("starlamp.tableBackdrop", "");
        Path tableBgPath = bgProp.isBlank() ? null : Path.of(bgProp);

        try (StarlampDraw d = new StarlampDraw();
                StarlampGlass glass = new StarlampGlass()) {
            renderCardsGallery(d, outDir.resolve("v4-cards-gallery.png"));
            renderInGameHudSheet(d, glass, tableBgPath, outDir.resolve("v4-ingame-hud.png"));
            renderDynamicCompassSheet(
                    d, glass, tableBgPath, outDir.resolve("v7-compass-2p-3p-drag.png"));
            renderJudgesSheet(
                    d, glass, tableBgPath, outDir.resolve("v5-modals-wheel-startide.png"));
            renderLobbySheet(d, glass, tableBgPath, outDir.resolve("v6-lobby.png"));
            renderLobbyStatesSheet(
                    d, glass, tableBgPath, outDir.resolve("v7-lobby-disabled-guest.png"));
            renderResultSheet(d, glass, tableBgPath, outDir.resolve("v6-result.png"));
        }
        System.out.println("Generated Starlamp Cards Skija previews in: " + outDir);
    }

    private static float folioPreviewScale(int w, int h) {
        float byW = (w * 0.56f) / StarlampOverlayRenderer.FOLIO_W;
        float byH = (h * 0.58f) / StarlampOverlayRenderer.FOLIO_H;
        return Math.max(0.55f, Math.min(1.0f, Math.min(byW, byH)));
    }

    private static void saveSurface(Surface surface, Path target) throws Exception {
        try (Image snap = surface.makeImageSnapshot();
                Data png = snap.encodeToData(EncodedImageFormat.PNG)) {
            if (png == null) throw new IllegalStateException("PNG encode failed: " + target);
            Files.write(target, png.getBytes());
        }
    }

    private static void drawWinterNightBackdrop(Canvas c, StarlampDraw d) {
        d.fillLinearRRect(
                c,
                0,
                0,
                W,
                H,
                0f,
                0,
                0,
                W,
                H,
                new int[] {0xFF0E1629, 0xFF17233F, 0xFF0C1222},
                new float[] {0f, 0.5f, 1f});
        d.drawGlowCircle(c, W * 0.25f, H * 0.22f, 480f, 0x227BE8DF, 0x007BE8DF);
        d.drawGlowCircle(c, W * 0.78f, H * 0.75f, 520f, 0x22E4C98E, 0x00E4C98E);
    }

    /**
     * Paints a realistic, bright Winter-Station lantern parlor + octagonal card table scene (proves
     * zero gameplay dim/blur in-game and provides rich color/luminance variation behind frosted
     * glass surfaces!).
     */
    private static void drawBrightParlorTabletopScene(Canvas c, StarlampDraw d, Path tableBgPath)
            throws Exception {
        // Warm bright winter station parlor atmosphere (cohesive lantern oak + snowy frost glow)
        d.fillLinearRRect(
                c,
                0,
                0,
                W,
                H,
                0f,
                0,
                0,
                0,
                H,
                new int[] {0xFF233648, 0xFF1A2836, 0xFF282019, 0xFF1B1510},
                new float[] {0f, 0.36f, 0.70f, 1f});

        // Soft organic winter-parlor lantern & window light bokeh (zero boxy seams)
        d.drawGlowCircle(c, W * 0.14f, H * 0.16f, 380f, 0x528EC5E0, 0x008EC5E0);
        d.drawGlowCircle(c, W * 0.86f, H * 0.16f, 380f, 0x4E8EC5E0, 0x008EC5E0);
        d.drawGlowCircle(c, W * 0.18f, H * 0.62f, 360f, 0x5CEAB86B, 0x00EAB86B);
        d.drawGlowCircle(c, W * 0.82f, H * 0.58f, 380f, 0x56EAB86B, 0x00EAB86B);
        d.drawGlowCircle(c, W * 0.50f, H * 0.44f, 480f, 0x4892CCE6, 0x0092CCE6);

        if (tableBgPath != null && Files.exists(tableBgPath)) {
            byte[] bytes = Files.readAllBytes(tableBgPath);
            try (Image bg = Image.makeFromEncoded(bytes)) {
                float cropTop = 48f;
                float cropBot = 48f;
                Rect src =
                        Rect.makeXYWH(
                                0f, cropTop, bg.getWidth(), bg.getHeight() - cropTop - cropBot);
                float scale = Math.min(W * 0.64f / src.getWidth(), H * 0.70f / src.getHeight());
                float dw = src.getWidth() * scale;
                float dh = src.getHeight() * scale;
                Rect dst = Rect.makeXYWH((W - dw) * 0.5f, (H - dh) * 0.44f, dw, dh);
                // Softly round and feather the table render into the parlor atmosphere
                int save = c.saveLayer(dst, null);
                try {
                    c.drawImageRect(bg, src, dst, SamplingMode.LINEAR, null, true);
                    float fcx = dst.getLeft() + dw * 0.5f;
                    float fcy = dst.getTop() + dh * 0.5f;
                    float fr = Math.max(dw, dh) * 0.54f;
                    try (Shader mask =
                            Shader.makeRadialGradient(
                                    fcx,
                                    fcy,
                                    fr,
                                    new int[] {0xFFFFFFFF, 0xFFFFFFFF, 0x00FFFFFF},
                                    new float[] {0f, 0.72f, 1f})) {
                        Paint mp = d.fill(0xFFFFFFFF);
                        mp.setBlendMode(BlendMode.DST_IN);
                        mp.setShader(mask);
                        c.drawRect(dst, mp);
                        mp.setShader(null);
                        mp.setBlendMode(BlendMode.SRC_OVER);
                    }
                } finally {
                    c.restoreToCount(save);
                }
            }
        } else {
            // Crisp procedural octagonal card table + bright starlamp felt when external PNG absent
            float tcx = W * 0.50f;
            float tcy = H * 0.52f;
            c.save();
            c.translate(tcx, tcy);
            c.scale(1.0f, 0.56f);
            drawOctagon(c, d, 0f, 0f, 420f, 0xFF6B4C35, 0xFFE4C98E, 4.0f);
            drawOctagon(c, d, 0f, 0f, 368f, 0xFF2E6385, 0x998EC5E0, 2.5f);
            c.drawCircle(0f, 0f, 220f, d.stroke(0x40E4C98E, 2.0f));
            d.drawIconStarlamp(c, 0f, 0f, 76f, 0x66E4C98E, 0x88FFF8E6);
            c.restore();
        }

        // Top discard card resting clearly on the bright card table center
        c.save();
        float tcx = W * 0.5f - 8f;
        float tcy = H * 0.42f;
        c.translate(tcx, tcy);
        c.scale(1.0f, 0.58f);
        StarlampDraw.rotateAround(c, -8f, 0f, 0f);
        StarlampCardArt.drawCard(
                c,
                d,
                StarlampCard.action(CardColor.FROST, CardKind.DRAW_TWO),
                -38f,
                -54f,
                76f,
                108f,
                true,
                false);
        c.restore();
    }

    private static void drawOctagon(
            Canvas c,
            StarlampDraw d,
            float cx,
            float cy,
            float r,
            int fillCol,
            int strokeCol,
            float sw) {
        try (PathBuilder pb = new PathBuilder()) {
            for (int i = 0; i < 8; i++) {
                double a = Math.toRadians(22.5 + i * 45.0);
                float px = cx + (float) Math.cos(a) * r;
                float py = cy + (float) Math.sin(a) * r;
                if (i == 0) pb.moveTo(px, py);
                else pb.lineTo(px, py);
            }
            pb.closePath();
            try (io.github.humbleui.skija.Path path = pb.build()) {
                c.drawPath(path, d.fill(fillCol));
                c.drawPath(path, d.stroke(strokeCol, sw));
            }
        }
    }

    private static void renderCardsGallery(StarlampDraw d, Path out) throws Exception {
        try (Surface s = Surface.makeRasterN32Premul(W, H)) {
            Canvas c = s.getCanvas();
            drawWinterNightBackdrop(c, d);

            d.drawTextLeft(
                    c, "星灯纸牌 · 全套冬驿手作卡面样稿（统一明亮清晰）", 64f, 70f, 28f, true, StarlampDraw.INK_PRIMARY);
            d.drawTextLeft(
                    c,
                    "暖棉纸卡边 · 冬驿四色（朱梅红 / 霜青蓝 / 暖珀黄 / 雪松绿）· 深夜烫金三万能牌 + 星盘牌背（取消不可出压暗）",
                    64f,
                    102f,
                    14f,
                    false,
                    StarlampDraw.INK_MUTED);

            List<StarlampCard> row1 =
                    List.of(
                            StarlampCard.number(CardColor.CRIMSON, 3),
                            StarlampCard.number(CardColor.FROST, 7),
                            StarlampCard.number(CardColor.AMBER, 6),
                            StarlampCard.number(CardColor.PINE, 9),
                            StarlampCard.action(CardColor.FROST, CardKind.SKIP),
                            StarlampCard.action(CardColor.CRIMSON, CardKind.REVERSE),
                            StarlampCard.action(CardColor.AMBER, CardKind.DRAW_TWO));

            float cw = 160f;
            float ch = 228f;
            float gap = 28f;
            float sx = (W - (row1.size() * cw + (row1.size() - 1) * gap)) * 0.5f;
            for (int i = 0; i < row1.size(); i++) {
                float x = sx + i * (cw + gap);
                float y = 152f;
                StarlampCardArt.drawCard(c, d, row1.get(i), x, y, cw, ch, true, i == 6);
                d.drawTextCentered(
                        c,
                        row1.get(i).displayName(),
                        x + cw * 0.5f,
                        y + ch + 24f,
                        13.5f,
                        true,
                        false,
                        StarlampDraw.INK_MUTED);
            }

            List<StarlampCard> wilds =
                    List.of(
                            StarlampCard.wild(CardKind.WILD_COLOR),
                            StarlampCard.wild(CardKind.WILD_WHEEL),
                            StarlampCard.wild(CardKind.WILD_STARTIDE));
            float cw2 = 176f;
            float ch2 = 252f;
            float gap2 = 42f;
            int count2 = 5;
            float sx2 = (W - (count2 * cw2 + (count2 - 1) * gap2)) * 0.5f;
            float y2 = 486f;

            for (int i = 0; i < wilds.size(); i++) {
                float x = sx2 + i * (cw2 + gap2);
                StarlampCardArt.drawCard(c, d, wilds.get(i), x, y2, cw2, ch2, true, i == 2);
                d.drawTextCentered(
                        c,
                        wilds.get(i).kind().zhName,
                        x + cw2 * 0.5f,
                        y2 + ch2 + 24f,
                        14.5f,
                        true,
                        false,
                        StarlampDraw.ACCENT_GOLD);
                d.drawTextCentered(
                        c,
                        wilds.get(i).kind().shortRule,
                        x + cw2 * 0.5f,
                        y2 + ch2 + 45f,
                        11.5f,
                        false,
                        false,
                        StarlampDraw.INK_MUTED);
            }

            float bx = sx2 + 3 * (cw2 + gap2);
            StarlampCardArt.drawCardBack(c, d, bx, y2, cw2, ch2);
            d.drawTextCentered(
                    c,
                    "星盘牌背",
                    bx + cw2 * 0.5f,
                    y2 + ch2 + 24f,
                    14.5f,
                    true,
                    false,
                    StarlampDraw.ACCENT_ICE);
            d.drawTextCentered(
                    c,
                    "呼应牌桌八角星盘",
                    bx + cw2 * 0.5f,
                    y2 + ch2 + 45f,
                    11.5f,
                    false,
                    false,
                    StarlampDraw.INK_MUTED);

            float dx = sx2 + 4 * (cw2 + gap2);
            StarlampCardArt.drawCard(
                    c, d, StarlampCard.number(CardColor.PINE, 5), dx, y2, cw2, ch2, false, false);
            d.drawTextCentered(
                    c,
                    "非本回合/不可出牌",
                    dx + cw2 * 0.5f,
                    y2 + ch2 + 24f,
                    14.5f,
                    true,
                    false,
                    StarlampDraw.INK_PRIMARY);
            d.drawTextCentered(
                    c,
                    "保持明亮清晰 · 零压暗",
                    dx + cw2 * 0.5f,
                    y2 + ch2 + 45f,
                    11.5f,
                    false,
                    false,
                    StarlampDraw.INK_MUTED);

            saveSurface(s, out);
        }
    }

    /**
     * Full In-Game HUD preview over a 100% bright, unblurred, undimmed tabletop backdrop,
     * showcasing every HUB frosted-glass HUD widget together (Turn Compass, transparent opponent
     * tag, frosted action confirm pill + countdown ring, quick-bubble button & drawer, warm
     * parchment speech bubbles, slide-in state toasts, and bright fan hand).
     */
    private static void renderInGameHudSheet(
            StarlampDraw d, StarlampGlass glass, Path tableBgPath, Path out) throws Exception {
        try (Surface s = Surface.makeRasterN32Premul(W, H)) {
            Canvas c = s.getCanvas();
            drawBrightParlorTabletopScene(c, d, tableBgPath);

            // Capture tabletop snapshot ONLY so frosted HUD widgets sample real glass behind them.
            // ZERO full-screen blur and ZERO darkening on the gameplay viewport!
            glass.captureBackdropFromSurface(s);

            List<StarlampOverlayRenderer.CompassSeat> seats =
                    List.of(
                            new StarlampOverlayRenderer.CompassSeat(
                                    2,
                                    "星夜兔",
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.PLAYER_RABBIT,
                                    null,
                                    7,
                                    true,
                                    "再来一叠 +4！"),
                            new StarlampOverlayRenderer.CompassSeat(
                                    3,
                                    "雪鸮",
                                    true,
                                    StarlampOverlayRenderer.AvatarKind.AI_OWL,
                                    null,
                                    4,
                                    false,
                                    ""),
                            new StarlampOverlayRenderer.CompassSeat(
                                    0,
                                    "云朵",
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.PLAYER_CLOUD,
                                    null,
                                    1,
                                    false,
                                    "别砸我…"),
                            new StarlampOverlayRenderer.CompassSeat(
                                    1,
                                    "灰狐",
                                    true,
                                    StarlampOverlayRenderer.AvatarKind.AI_FOX,
                                    null,
                                    6,
                                    false,
                                    ""));

            List<StarlampCard> hand =
                    List.of(
                            StarlampCard.number(CardColor.CRIMSON, 4),
                            StarlampCard.number(CardColor.FROST, 7),
                            StarlampCard.action(CardColor.FROST, CardKind.SKIP),
                            StarlampCard.action(CardColor.AMBER, CardKind.DRAW_TWO),
                            StarlampCard.wild(CardKind.WILD_COLOR),
                            StarlampCard.wild(CardKind.WILD_WHEEL),
                            StarlampCard.wild(CardKind.WILD_STARTIDE));
            boolean[] playable = {false, false, false, true, false, false, false};

            StarlampOverlayRenderer.HudState hud =
                    new StarlampOverlayRenderer.HudState(
                            seats, hand, playable, 3, CardColor.FROST, true, 2, false, "", true, 1);

            StarlampOverlayRenderer.renderInGameHud(c, d, glass, W, H, hud);

            // Transparent spatial active-opponent tag (Top-Center seat, zero heavy box)
            StarlampOverlayRenderer.renderSpatialActivePlayerTag(
                    c, d, W, H, 2, "云朵", 1, 1f, true, 0.64f);

            // Sleek HUB frosted-glass floating action confirm pill above hand
            StarlampOverlayRenderer.renderFloatingActionConfirmButton(
                    c, d, glass, W, H, "补牌 +2", StarlampDraw.ACCENT_GOLD, 0.62f, 1f, 0.35f);

            // Top-right HUB frosted-glass slide-in state toasts
            List<StarlampOverlayRenderer.ToastCardState> toasts =
                    List.of(
                            new StarlampOverlayRenderer.ToastCardState(
                                    1,
                                    StarlampDraw.ACCENT_GOLD,
                                    "轮到你的回合",
                                    "当前叠加 +2 · 拖出 +2 可继续叠",
                                    1f,
                                    1f,
                                    0f),
                            new StarlampOverlayRenderer.ToastCardState(
                                    4,
                                    StarlampDraw.ACCENT_CORAL,
                                    "雪鸮打出 +2 霜蓝",
                                    "下家须接 +2 或补摸 2 张",
                                    1f,
                                    1f,
                                    64f));
            StarlampOverlayRenderer.renderStateToasts(c, d, glass, W, toasts);

            glass.releaseOwnedBackdrop();
            saveSurface(s, out);
        }
    }

    /**
     * Showcases 2-player & 3-player frosted compasses, drag-to-play frosted pill & bright table.
     */
    private static void renderDynamicCompassSheet(
            StarlampDraw d, StarlampGlass glass, Path tableBgPath, Path out) throws Exception {
        try (Surface s = Surface.makeRasterN32Premul(W, H)) {
            Canvas c = s.getCanvas();
            drawBrightParlorTabletopScene(c, d, tableBgPath);
            glass.captureBackdropFromSurface(s);

            List<StarlampOverlayRenderer.CompassSeat> seats2p =
                    List.of(
                            new StarlampOverlayRenderer.CompassSeat(
                                    0,
                                    "星夜兔",
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.PLAYER_RABBIT,
                                    null,
                                    5,
                                    true,
                                    ""),
                            new StarlampOverlayRenderer.CompassSeat(
                                    2,
                                    "雪鸮",
                                    true,
                                    StarlampOverlayRenderer.AvatarKind.AI_OWL,
                                    null,
                                    3,
                                    false,
                                    ""));
            List<StarlampCard> hand =
                    List.of(
                            StarlampCard.number(CardColor.CRIMSON, 2),
                            StarlampCard.number(CardColor.FROST, 5),
                            StarlampCard.number(CardColor.AMBER, 8),
                            StarlampCard.action(CardColor.PINE, CardKind.REVERSE),
                            StarlampCard.wild(CardKind.WILD_COLOR));

            StarlampOverlayRenderer.HudState hud2p =
                    new StarlampOverlayRenderer.HudState(
                            seats2p,
                            hand,
                            new boolean[] {false, true, false, false, true},
                            -1,
                            CardColor.FROST,
                            true,
                            0,
                            false,
                            "",
                            false,
                            -1);

            List<StarlampOverlayRenderer.RenderedHandCard> dragPose =
                    List.of(
                            new StarlampOverlayRenderer.RenderedHandCard(
                                    hand.get(0),
                                    W * 0.5f - 114f,
                                    H - 102f,
                                    -9f,
                                    1f,
                                    1f,
                                    0f,
                                    false,
                                    0f),
                            new StarlampOverlayRenderer.RenderedHandCard(
                                    hand.get(1),
                                    W * 0.5f + 22f,
                                    H * 0.49f,
                                    7.5f,
                                    1.10f,
                                    1f,
                                    1f,
                                    true,
                                    1f),
                            new StarlampOverlayRenderer.RenderedHandCard(
                                    hand.get(2),
                                    W * 0.5f - 38f,
                                    H - 108f,
                                    -3f,
                                    1f,
                                    1f,
                                    0f,
                                    false,
                                    0f),
                            new StarlampOverlayRenderer.RenderedHandCard(
                                    hand.get(3),
                                    W * 0.5f + 38f,
                                    H - 108f,
                                    3f,
                                    1f,
                                    1f,
                                    0f,
                                    false,
                                    0f),
                            new StarlampOverlayRenderer.RenderedHandCard(
                                    hand.get(4),
                                    W * 0.5f + 114f,
                                    H - 102f,
                                    9f,
                                    1f,
                                    1f,
                                    0f,
                                    false,
                                    0f));

            StarlampOverlayRenderer.HudAnimState settled2p =
                    StarlampOverlayRenderer.HudAnimState.settled(hud2p);
            StarlampOverlayRenderer.HudAnimState anim2p =
                    new StarlampOverlayRenderer.HudAnimState(
                            1f,
                            settled2p.compassRingAngleDeg(),
                            true,
                            settled2p.blendedSuitColor(),
                            -1f,
                            1f,
                            settled2p.seatActiveT(),
                            null,
                            1f,
                            0f,
                            0f,
                            0f,
                            0f,
                            List.of(),
                            dragPose,
                            List.of(),
                            1f,
                            0f,
                            "");
            StarlampOverlayRenderer.renderInGameHud(c, d, glass, W, H, hud2p, anim2p);

            // Inset preview on upper-right: 3-player frosted compass (3 avatars + 3 curved arrows)
            List<StarlampOverlayRenderer.CompassSeat> seats3p =
                    List.of(
                            new StarlampOverlayRenderer.CompassSeat(
                                    0,
                                    "星夜兔",
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.PLAYER_RABBIT,
                                    null,
                                    6,
                                    false,
                                    ""),
                            new StarlampOverlayRenderer.CompassSeat(
                                    1,
                                    "灰狐",
                                    true,
                                    StarlampOverlayRenderer.AvatarKind.AI_FOX,
                                    null,
                                    4,
                                    true,
                                    ""),
                            new StarlampOverlayRenderer.CompassSeat(
                                    2,
                                    "松鼠",
                                    true,
                                    StarlampOverlayRenderer.AvatarKind.AI_SQUIRREL,
                                    null,
                                    2,
                                    false,
                                    ""));
            StarlampOverlayRenderer.HudState hud3p =
                    new StarlampOverlayRenderer.HudState(
                            seats3p,
                            List.of(),
                            new boolean[0],
                            -1,
                            CardColor.AMBER,
                            false,
                            0,
                            true,
                            "灰狐",
                            false,
                            -1);
            c.save();
            c.translate(W - 220f, 0f);
            c.clipRect(Rect.makeXYWH(0f, 0f, 220f, 196f), ClipMode.INTERSECT, true);
            StarlampOverlayRenderer.renderInGameHud(c, d, glass, 220, 320, hud3p);
            c.restore();

            glass.releaseOwnedBackdrop();
            saveSurface(s, out);
        }
    }

    /**
     * Showcases all 3 black-card floating dials over bright unblurred tabletop + 4 tinted wilds.
     */
    private static void renderJudgesSheet(
            StarlampDraw d, StarlampGlass glass, Path tableBgPath, Path out) throws Exception {
        try (Surface s = Surface.makeRasterN32Premul(W, H)) {
            Canvas c = s.getCanvas();
            drawBrightParlorTabletopScene(c, d, tableBgPath);
            glass.captureBackdropFromSurface(s);

            StarlampOverlayRenderer.renderColorPickerCard(c, d, glass, 320f, 330f);
            StarlampOverlayRenderer.renderWheelJudgeCard(c, d, glass, 800f, 330f);
            StarlampOverlayRenderer.renderStarTideJudgeCard(c, d, glass, 1280f, 330f);

            d.drawTextCenteredWithSoftGlow(
                    c,
                    "焕色牌打出落桌后效果（底色变为所选颜色，图案保持不变）",
                    W * 0.5f,
                    552f,
                    14.5f,
                    true,
                    false,
                    StarlampDraw.INK_PRIMARY,
                    0xCC060D16,
                    3.2f);
            CardColor[] chosen = {
                CardColor.CRIMSON, CardColor.FROST, CardColor.AMBER, CardColor.PINE
            };
            float cw = 124f;
            float ch = 178f;
            float gap = 40f;
            float sx = (W - (chosen.length * cw + (chosen.length - 1) * gap)) * 0.5f;
            StarlampCard wildColor = StarlampCard.wild(CardKind.WILD_COLOR);
            for (int i = 0; i < chosen.length; i++) {
                StarlampCardArt.drawCard(
                        c,
                        d,
                        wildColor,
                        chosen[i],
                        sx + i * (cw + gap),
                        586f,
                        cw,
                        ch,
                        true,
                        i == 1);
            }

            glass.releaseOwnedBackdrop();
            saveSurface(s, out);
        }
    }

    private static void renderLobbySheet(
            StarlampDraw d, StarlampGlass glass, Path tableBgPath, Path out) throws Exception {
        try (Surface s = Surface.makeRasterN32Premul(W, H)) {
            Canvas c = s.getCanvas();
            drawBrightParlorTabletopScene(c, d, tableBgPath);
            glass.captureBackdropFromSurface(s);
            StarlampFolioRenderer.renderModalBackdrop(c, glass, W, H, 1f);

            List<StarlampOverlayRenderer.LobbySeat> seats =
                    List.of(
                            new StarlampOverlayRenderer.LobbySeat(
                                    "北",
                                    "北席",
                                    true,
                                    true,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.PLAYER_RABBIT,
                                    "星夜兔",
                                    "人类旅人 · 主位"),
                            new StarlampOverlayRenderer.LobbySeat(
                                    "东",
                                    "东席",
                                    true,
                                    false,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.PLAYER_CLOUD,
                                    "云朵",
                                    "人类旅人 · 已入座"),
                            new StarlampOverlayRenderer.LobbySeat(
                                    "南",
                                    "南席",
                                    true,
                                    false,
                                    true,
                                    StarlampOverlayRenderer.AvatarKind.AI_OWL,
                                    "雪鸮",
                                    "冬驿牌友 · 适中"),
                            new StarlampOverlayRenderer.LobbySeat(
                                    "西",
                                    "西席",
                                    false,
                                    false,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.AI_FOX,
                                    "",
                                    ""));

            float fScale = folioPreviewScale(W, H);
            c.save();
            c.translate(W * 0.5f, H * 0.5f);
            c.scale(fScale, fScale);
            c.translate(
                    -StarlampOverlayRenderer.FOLIO_W * 0.5f,
                    -StarlampOverlayRenderer.FOLIO_H * 0.5f);
            StarlampFolioRenderer.renderLobbyFolio(
                    c,
                    d,
                    glass,
                    0f,
                    0f,
                    seats,
                    StarlampOverlayRenderer.LobbyAnimState.settled(true));
            c.restore();

            glass.releaseOwnedBackdrop();
            saveSurface(s, out);
        }
    }

    /** Side-by-side verification of 1-player disabled host state and non-host waiting state. */
    private static void renderLobbyStatesSheet(
            StarlampDraw d, StarlampGlass glass, Path tableBgPath, Path out) throws Exception {
        try (Surface s = Surface.makeRasterN32Premul(W, H)) {
            Canvas c = s.getCanvas();
            drawBrightParlorTabletopScene(c, d, tableBgPath);
            glass.captureBackdropFromSurface(s);
            StarlampFolioRenderer.renderModalBackdrop(c, glass, W, H, 1f);

            List<StarlampOverlayRenderer.LobbySeat> soloHostSeats =
                    List.of(
                            new StarlampOverlayRenderer.LobbySeat(
                                    "北",
                                    "北席",
                                    true,
                                    true,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.PLAYER_RABBIT,
                                    "星夜兔",
                                    "人类旅人 · 主位"),
                            new StarlampOverlayRenderer.LobbySeat(
                                    "东",
                                    "东席",
                                    false,
                                    false,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.AI_OWL,
                                    "",
                                    ""),
                            new StarlampOverlayRenderer.LobbySeat(
                                    "南",
                                    "南席",
                                    false,
                                    false,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.AI_FOX,
                                    "",
                                    ""),
                            new StarlampOverlayRenderer.LobbySeat(
                                    "西",
                                    "西席",
                                    false,
                                    false,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.AI_DEER,
                                    "",
                                    ""));

            List<StarlampOverlayRenderer.LobbySeat> guestViewSeats =
                    List.of(
                            new StarlampOverlayRenderer.LobbySeat(
                                    "北",
                                    "北席",
                                    true,
                                    true,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.PLAYER_RABBIT,
                                    "星夜兔",
                                    "人类旅人 · 主位"),
                            new StarlampOverlayRenderer.LobbySeat(
                                    "东",
                                    "东席",
                                    true,
                                    false,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.PLAYER_CLOUD,
                                    "云朵",
                                    "人类旅人 · 已入座"),
                            new StarlampOverlayRenderer.LobbySeat(
                                    "南",
                                    "南席",
                                    true,
                                    false,
                                    true,
                                    StarlampOverlayRenderer.AvatarKind.AI_OWL,
                                    "雪鸮",
                                    "冬驿牌友 · 适中"),
                            new StarlampOverlayRenderer.LobbySeat(
                                    "西",
                                    "西席",
                                    false,
                                    false,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.AI_FOX,
                                    "",
                                    ""));

            float sc = 0.80f;
            // Left: 1-player host (disabled start button)
            c.save();
            c.translate(W * 0.26f, H * 0.52f);
            c.scale(sc, sc);
            c.translate(
                    -StarlampOverlayRenderer.FOLIO_W * 0.5f,
                    -StarlampOverlayRenderer.FOLIO_H * 0.5f);
            StarlampFolioRenderer.renderLobbyFolio(
                    c,
                    d,
                    glass,
                    0f,
                    0f,
                    soloHostSeats,
                    StarlampOverlayRenderer.LobbyAnimState.settled(true));
            c.restore();

            // Right: non-host guest view (no AI buttons, quiet waiting plaque)
            c.save();
            c.translate(W * 0.74f, H * 0.52f);
            c.scale(sc, sc);
            c.translate(
                    -StarlampOverlayRenderer.FOLIO_W * 0.5f,
                    -StarlampOverlayRenderer.FOLIO_H * 0.5f);
            StarlampFolioRenderer.renderLobbyFolio(
                    c,
                    d,
                    glass,
                    0f,
                    0f,
                    guestViewSeats,
                    StarlampOverlayRenderer.LobbyAnimState.settled(false));
            c.restore();

            d.drawTextCenteredWithSoftGlow(
                    c,
                    "左：仅 1 人入座（开始按钮置灰禁用）   |   右：非房主视角（无 AI 操作钮 + 静候开局）",
                    W * 0.5f,
                    88f,
                    15f,
                    true,
                    false,
                    StarlampDraw.ACCENT_GOLD,
                    0xCC060D16,
                    3.0f);

            glass.releaseOwnedBackdrop();
            saveSurface(s, out);
        }
    }

    private static void renderResultSheet(
            StarlampDraw d, StarlampGlass glass, Path tableBgPath, Path out) throws Exception {
        try (Surface s = Surface.makeRasterN32Premul(W, H)) {
            Canvas c = s.getCanvas();
            drawBrightParlorTabletopScene(c, d, tableBgPath);
            glass.captureBackdropFromSurface(s);
            StarlampFolioRenderer.renderModalBackdrop(c, glass, W, H, 1f);

            List<StarlampOverlayRenderer.ResultEntry> entries =
                    List.of(
                            new StarlampOverlayRenderer.ResultEntry(
                                    1,
                                    "星夜兔",
                                    true,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.PLAYER_RABBIT,
                                    0,
                                    "本局胜出 · 率先清空全部手牌"),
                            new StarlampOverlayRenderer.ResultEntry(
                                    2,
                                    "雪鸮",
                                    false,
                                    true,
                                    StarlampOverlayRenderer.AvatarKind.AI_OWL,
                                    2,
                                    "仅差两张 · 末轮未接上花色"),
                            new StarlampOverlayRenderer.ResultEntry(
                                    3,
                                    "云朵",
                                    false,
                                    false,
                                    StarlampOverlayRenderer.AvatarKind.PLAYER_CLOUD,
                                    5,
                                    "本局躲过 1 次星潮判定"),
                            new StarlampOverlayRenderer.ResultEntry(
                                    4,
                                    "灰狐",
                                    false,
                                    true,
                                    StarlampOverlayRenderer.AvatarKind.AI_FOX,
                                    8,
                                    "触发过转盘 +4 补牌"));

            float fScale = folioPreviewScale(W, H);
            c.save();
            c.translate(W * 0.5f, H * 0.5f);
            c.scale(fScale, fScale);
            c.translate(
                    -StarlampOverlayRenderer.FOLIO_W * 0.5f,
                    -StarlampOverlayRenderer.FOLIO_H * 0.5f);
            StarlampFolioRenderer.renderResultFolio(
                    c,
                    d,
                    glass,
                    0f,
                    0f,
                    entries,
                    StarlampCard.number(CardColor.FROST, 7),
                    18,
                    "03:42",
                    StarlampOverlayRenderer.ResultAnimState.settled(),
                    true);
            c.restore();

            glass.releaseOwnedBackdrop();
            saveSurface(s, out);
        }
    }
}

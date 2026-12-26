/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import cn.pixelmc.starlampcards.client.ui.StarlampGlass.GlassPreset;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.AvatarKind;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.LobbyAnimState;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.LobbySeat;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.ResultAnimState;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.ResultEntry;
import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.ClipMode;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.PathBuilder;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;

import java.util.List;

/**
 * HUB Winter Station (旅人手册·冬日驿站) frosted-glass Lobby and Match Result modal renderer for Starlamp
 * Cards.
 *
 * <p>Provides a single source of truth for all Lobby and Result interactive hitboxes so {@code
 * StarlampTableScreen} click/hover tests stay pixel-identical to rendered geometry.
 */
public final class StarlampFolioRenderer {
    public static final float FOLIO_W = StarlampOverlayRenderer.FOLIO_W;
    public static final float FOLIO_H = StarlampOverlayRenderer.FOLIO_H;

    private static final float PAD_X = 28f;
    private static final float HEADER_H = 82f;
    private static final float BODY_Y = 98f;
    private static final float BODY_H = 342f;
    private static final float FOOTER_Y = FOLIO_H - 66f;
    private static final float FOOTER_BTN_Y = FOLIO_H - 52f;
    private static final float FOOTER_BTN_H = 38f;
    private static final float CLOSE_RADIUS = 16f;

    private static final float LOBBY_LEFT_W = 304f;
    private static final float RESULT_LEFT_W = 310f;
    private static final float COL_GAP = 20f;
    private static final float SEAT_GRID_TOP_OFFSET = 26f;
    private static final float SEAT_GRID_GAP = 14f;

    private static final float ADD_AI_BTN_W = 116f;
    private static final float ADD_AI_BTN_H = 32f;
    private static final float ADD_AI_BTN_TOP_OFFSET = 78f;
    private static final float REMOVE_AI_BTN_W = 62f;
    private static final float REMOVE_AI_BTN_H = 26f;

    private StarlampFolioRenderer() {}

    static float championX() {
        return PAD_X + RESULT_LEFT_W * .5f;
    }

    static float championY() {
        return BODY_Y + 120f;
    }

    // =========================================================================
    // Single Source of Truth Hitboxes & Layout Helpers
    // =========================================================================

    public static float folioCloseCenterX(float x) {
        return x + FOLIO_W - 44f;
    }

    public static float folioCloseCenterY(float y) {
        return y + 41f;
    }

    public static float folioCloseRadius() {
        return CLOSE_RADIUS;
    }

    public static Rect lobbyCloseRect(float x, float y) {
        float cx = folioCloseCenterX(x);
        float cy = folioCloseCenterY(y);
        return Rect.makeXYWH(
                cx - CLOSE_RADIUS, cy - CLOSE_RADIUS, CLOSE_RADIUS * 2f, CLOSE_RADIUS * 2f);
    }

    public static Rect lobbyCloseRect() {
        return lobbyCloseRect(0f, 0f);
    }

    public static Rect lobbyLeaveRect(float x, float y) {
        return Rect.makeXYWH(x + FOLIO_W - 300f, y + FOOTER_BTN_Y, 108f, FOOTER_BTN_H);
    }

    public static Rect lobbyLeaveRect() {
        return lobbyLeaveRect(0f, 0f);
    }

    public static Rect lobbyStartRect(float x, float y) {
        return Rect.makeXYWH(x + FOLIO_W - 180f, y + FOOTER_BTN_Y, 152f, FOOTER_BTN_H);
    }

    public static Rect lobbyStartRect() {
        return lobbyStartRect(0f, 0f);
    }

    public static Rect lobbySeatCardRect(float x, float y, int slot) {
        int s = Math.max(0, Math.min(3, slot));
        float rightX = x + PAD_X + LOBBY_LEFT_W + COL_GAP;
        float rightW = FOLIO_W - PAD_X - (rightX - x);
        float gridY = y + BODY_Y + SEAT_GRID_TOP_OFFSET;
        float cardW = (rightW - SEAT_GRID_GAP) * 0.5f;
        float cardH = (BODY_H - SEAT_GRID_TOP_OFFSET - SEAT_GRID_GAP) * 0.5f;
        int col = s % 2;
        int row = s / 2;
        return Rect.makeXYWH(
                rightX + col * (cardW + SEAT_GRID_GAP),
                gridY + row * (cardH + SEAT_GRID_GAP),
                cardW,
                cardH);
    }

    public static Rect lobbyAddAiRect(float x, float y, int slot) {
        Rect card = lobbySeatCardRect(x, y, slot);
        return Rect.makeXYWH(
                card.getLeft() + (card.getWidth() - ADD_AI_BTN_W) * 0.5f,
                card.getTop() + ADD_AI_BTN_TOP_OFFSET,
                ADD_AI_BTN_W,
                ADD_AI_BTN_H);
    }

    public static float entranceOffset(float enterT) {
        return 26f * (1 - StarlampOverlayRenderer.easeOutBack(clamp01(enterT)));
    }

    public static Rect lobbyRemoveAiRect(float x, float y, int slot) {
        Rect card = lobbySeatCardRect(x, y, slot);
        return Rect.makeXYWH(
                card.getRight() - REMOVE_AI_BTN_W - 14f,
                card.getBottom() - REMOVE_AI_BTN_H - 9f,
                REMOVE_AI_BTN_W,
                REMOVE_AI_BTN_H);
    }

    /**
     * Unified seat-card interactive action rect (centered "+ 添加 AI" when empty, bottom-right "移除"
     * when occupied by an AI).
     */
    public static Rect lobbySeatActionRect(float x, float y, int slot, boolean occupied) {
        return occupied ? lobbyRemoveAiRect(x, y, slot) : lobbyAddAiRect(x, y, slot);
    }

    public static Rect lobbySeatActionRect(int slot, boolean occupied) {
        return lobbySeatActionRect(0f, 0f, slot, occupied);
    }

    /** Convenience single-arg overload returning the empty-slot "+ 添加 AI" button rect at origin. */
    public static Rect lobbySeatActionRect(int slot) {
        return lobbyAddAiRect(0f, 0f, slot);
    }

    public static Rect resultCloseRect(float x, float y) {
        return lobbyCloseRect(x, y);
    }

    public static Rect resultCloseRect() {
        return resultCloseRect(0f, 0f);
    }

    public static Rect resultLeaveRect(float x, float y) {
        return Rect.makeXYWH(x + FOLIO_W - 284f, y + FOOTER_BTN_Y, 108f, FOOTER_BTN_H);
    }

    public static Rect resultLeaveRect() {
        return resultLeaveRect(0f, 0f);
    }

    public static Rect resultAgainRect(float x, float y) {
        return Rect.makeXYWH(x + FOLIO_W - 164f, y + FOOTER_BTN_Y, 136f, FOOTER_BTN_H);
    }

    public static Rect resultAgainRect() {
        return resultAgainRect(0f, 0f);
    }

    public static Rect resultRematchRect(float x, float y) {
        return resultAgainRect(x, y);
    }

    // =========================================================================
    // Modal Scene-Blur Backdrop (LOBBY & FINISHED ONLY — NEVER DURING GAMEPLAY)
    // =========================================================================

    /**
     * Draws HUB Winter Station's subtle scene-blur backdrop and winter pine-slate veil behind Lobby
     * and Match Result modals. Never call during active gameplay phases.
     */
    public static void renderModalBackdrop(
            Canvas c, StarlampGlass glass, float viewportW, float viewportH, float scrimAlpha) {
        float a = clamp01(scrimAlpha);
        if (a <= 0.001f) {
            return;
        }
        if (glass != null) {
            glass.drawModalBackdrop(c, viewportW, viewportH, a);
        }
    }

    // =========================================================================
    // Lobby Folio (星灯纸牌 · 桌边组局)
    // =========================================================================

    public static void renderLobbyFolio(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            List<LobbySeat> seats) {
        renderLobbyFolio(c, d, glass, x, y, seats, LobbyAnimState.settled(true));
    }

    public static void renderLobbyFolio(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            List<LobbySeat> seats,
            LobbyAnimState anim) {
        if (glass == null) {
            try (StarlampGlass fallback = new StarlampGlass()) {
                renderLobbyFolioInternal(c, d, fallback, x, y, seats, anim);
            }
            return;
        }
        renderLobbyFolioInternal(c, d, glass, x, y, seats, anim);
    }

    private static void renderLobbyFolioInternal(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            List<LobbySeat> seats,
            LobbyAnimState anim) {
        LobbyAnimState a = (anim != null) ? anim : LobbyAnimState.settled(true);
        List<LobbySeat> safeSeats = (seats != null) ? seats : List.of();
        float w = FOLIO_W;
        float h = FOLIO_H;
        float enterT = clamp01(a.enterT());
        float enterAlpha = clamp01(enterT * 1.35f);
        // Preserve a single pixel density for labels through the entrance. Scaling the
        // whole folio creates a new set of glyphs every frame on high-DPI screens.
        float rise = entranceOffset(enterT);

        int layer =
                StarlampDraw.saveLayerAlpha(
                        c, Rect.makeXYWH(x - 64f, y - 56f, w + 128f, h + 120f), enterAlpha);
        c.save();
        c.translate(0, rise);

        drawFolioShell(
                c,
                d,
                glass,
                x,
                y,
                w,
                h,
                "星灯纸牌 · 桌边组局",
                a.viewerIsHost() ? "邀请旅人落座，或添置冬驿牌友补齐开局" : "已入座星灯牌桌，静候房主开启本局",
                false,
                a.closeHover());

        int occupiedCount = 0;
        for (LobbySeat s : safeSeats) {
            if (s.occupied()) occupiedCount++;
        }
        drawLobbyReadinessPill(c, d, glass, x, y, occupiedCount);

        // Draw the table first and let the place cards follow by one short beat.
        // This also keeps first-frame atlas uploads out of the initial glass pass.
        float bodyAlpha = StarlampMotionArt.smooth(enterT, .09f, .54f);
        if (bodyAlpha > .001f) {
            float bodyY = y + BODY_Y;
            float bodyH = BODY_H;
            int body =
                    StarlampDraw.saveLayerAlpha(
                            c, Rect.makeXYWH(x - 12, bodyY - 24, w + 24, bodyH + 48), bodyAlpha);

            // --- Left Column: Clean Frosted Tabletop Seat Preview Diagram ---
            float leftX = x + PAD_X;
            float leftW = LOBBY_LEFT_W;
            glass.drawFrostedSurface(
                    c, leftX, bodyY, leftW, bodyH, StarlampDraw.R_SUB_CARD, GlassPreset.SUB_CARD);

            d.drawTextLeft(
                    c, "牌桌席位", leftX + 18f, bodyY + 26f, 12.5f, true, StarlampDraw.INK_PRIMARY);
            d.drawTextRight(
                    c,
                    "逆时针轮转",
                    leftX + leftW - 18f,
                    bodyY + 26f,
                    11f,
                    false,
                    false,
                    StarlampDraw.INK_MUTED);
            d.drawDividerH(
                    c,
                    leftX + 16f,
                    leftX + leftW - 16f,
                    bodyY + 38f,
                    StarlampDraw.HAIRLINE_DIVIDER);

            drawTableTopDiagram(c, d, glass, leftX + leftW * 0.5f, bodyY + 168f, safeSeats, a);

            // Concise single-line rule ledger at bottom of left column
            float ruleY = bodyY + bodyH - 44f;
            d.drawDividerH(
                    c, leftX + 16f, leftX + leftW - 16f, ruleY, StarlampDraw.HAIRLINE_DIVIDER);
            d.drawTextCentered(
                    c,
                    "7 张起手 · 无牌自动摸 · 2–4 人",
                    leftX + leftW * 0.5f,
                    ruleY + 22f,
                    11.5f,
                    false,
                    false,
                    StarlampDraw.INK_SECONDARY);

            c.restoreToCount(body);

            float seatsAlpha = StarlampMotionArt.smooth(enterT, .19f, .68f);
            if (seatsAlpha > .001f) {
                int places =
                        StarlampDraw.saveLayerAlpha(
                                c,
                                Rect.makeXYWH(x - 12, bodyY - 24, w + 24, bodyH + 48),
                                seatsAlpha);
                // --- Right Column: Clean 2x2 Frosted Seat Grid ---
                float rightX = leftX + leftW + COL_GAP;
                float rightW = w - PAD_X - (rightX - x);
                d.drawTextLeft(
                        c, "四席整备", rightX + 2f, bodyY + 14f, 12.5f, true, StarlampDraw.INK_PRIMARY);
                d.drawTextRight(
                        c,
                        a.viewerIsHost() ? "房主可添置或移除 AI 牌友" : "由房主整备席位并开局",
                        rightX + rightW - 2f,
                        bodyY + 14f,
                        11f,
                        false,
                        false,
                        StarlampDraw.INK_MUTED);

                for (int i = 0; i < Math.min(4, safeSeats.size()); i++) {
                    Rect cardRect = lobbySeatCardRect(x, y, i);
                    float pop =
                            (a.seatPopT() != null && i < a.seatPopT().length)
                                    ? clamp01(a.seatPopT()[i])
                                    : 1f;
                    float btnHov =
                            (a.seatBtnHover() != null && i < a.seatBtnHover().length)
                                    ? clamp01(a.seatBtnHover()[i])
                                    : 0f;
                    LobbySeat prev =
                            (a.prevSeats() != null && i < a.prevSeats().length)
                                    ? a.prevSeats()[i]
                                    : null;
                    drawLobbySeatCard(
                            c,
                            d,
                            glass,
                            cardRect,
                            safeSeats.get(i),
                            prev,
                            pop,
                            btnHov,
                            a.viewerIsHost());
                }

                c.restoreToCount(places);
            }
        }

        float footerAlpha = StarlampMotionArt.smooth(enterT, .24f, .79f);
        if (footerAlpha > .001f) {
            float footY = y + FOOTER_Y;
            int footer =
                    StarlampDraw.saveLayerAlpha(
                            c,
                            Rect.makeXYWH(x - 12, footY - 12, w + 24, h - FOOTER_Y + 24),
                            footerAlpha);
            d.drawDividerH(c, x + PAD_X, x + w - PAD_X, footY, StarlampDraw.HAIRLINE_DIVIDER);
            d.drawTextLeft(
                    c,
                    "开局后自动隐藏原版 HUD，保留纯净第一人称牌桌视角",
                    x + PAD_X,
                    footY + 37f,
                    11.5f,
                    false,
                    StarlampDraw.INK_MUTED);

            Rect leaveRect = lobbyLeaveRect(x, y);
            drawSecondaryGlassButton(c, d, glass, leaveRect, "离开牌桌", a.leaveHover());

            Rect startRect = lobbyStartRect(x, y);
            if (!a.viewerIsHost()) {
                drawWaitingPlaque(c, d, glass, startRect, "等待房主开局", a.pulseSec());
            } else if (occupiedCount < 2) {
                drawDisabledGlassButton(
                        c, d, glass, startRect, "至少需 2 人 (" + occupiedCount + "/4)");
            } else {
                drawPrimaryGlassButton(
                        c, d, glass, startRect, "开始对局 (" + occupiedCount + "/4)", a.startHover());
            }

            c.restoreToCount(footer);
        }
        c.restore();
        c.restoreToCount(layer);
    }

    // =========================================================================
    // Match Result Folio (本局终盘 · 星灯结算)
    // =========================================================================

    public static void renderResultFolio(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            List<ResultEntry> entries,
            StarlampCard winningCard,
            int totalRounds,
            String durationText) {
        renderResultFolio(
                c,
                d,
                glass,
                x,
                y,
                entries,
                winningCard,
                totalRounds,
                durationText,
                ResultAnimState.settled(),
                true);
    }

    public static void renderResultFolio(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            List<ResultEntry> entries,
            StarlampCard winningCard,
            int totalRounds,
            String durationText,
            ResultAnimState anim) {
        renderResultFolio(
                c, d, glass, x, y, entries, winningCard, totalRounds, durationText, anim, true);
    }

    public static void renderResultFolio(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            List<ResultEntry> entries,
            StarlampCard winningCard,
            int totalRounds,
            String durationText,
            ResultAnimState anim,
            boolean viewerIsHost) {
        if (glass == null) {
            try (StarlampGlass fallback = new StarlampGlass()) {
                renderResultFolioInternal(
                        c,
                        d,
                        fallback,
                        x,
                        y,
                        entries,
                        winningCard,
                        totalRounds,
                        durationText,
                        anim,
                        viewerIsHost);
            }
            return;
        }
        renderResultFolioInternal(
                c,
                d,
                glass,
                x,
                y,
                entries,
                winningCard,
                totalRounds,
                durationText,
                anim,
                viewerIsHost);
    }

    private static void renderResultFolioInternal(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            List<ResultEntry> entries,
            StarlampCard winningCard,
            int totalRounds,
            String durationText,
            ResultAnimState anim,
            boolean viewerIsHost) {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        ResultAnimState a = (anim != null) ? anim : ResultAnimState.settled();
        StarlampCard safeWinCard =
                (winningCard != null) ? winningCard : StarlampCard.number(CardColor.FROST, 7);
        String safeDuration =
                (durationText != null && !durationText.isEmpty()) ? durationText : "00:00";

        float w = FOLIO_W;
        float h = FOLIO_H;
        float enterT = clamp01(a.enterT());
        float enterAlpha = clamp01(enterT * 1.35f);
        // Preserve a single pixel density for labels through the entrance. Scaling the
        // whole folio creates a new set of glyphs every frame on high-DPI screens.
        float rise = entranceOffset(enterT);

        int layer =
                StarlampDraw.saveLayerAlpha(
                        c, Rect.makeXYWH(x - 64f, y - 56f, w + 128f, h + 120f), enterAlpha);
        c.save();
        c.translate(0, rise);

        drawFolioShell(
                c,
                d,
                glass,
                x,
                y,
                w,
                h,
                "本局终盘 · 星灯结算",
                "灯火落定，本局手牌战报已收录于冬驿案头",
                true,
                a.closeHover());

        drawResultMetaPill(c, d, glass, x, y, Math.max(1, totalRounds), safeDuration);

        ResultEntry winner = entries.get(0);
        float bodyY = y + BODY_Y;
        float bodyH = BODY_H;

        // --- Left Column: Restrained Celebratory Champion Showcase Card ---
        float leftX = x + PAD_X;
        float leftW = RESULT_LEFT_W;
        float winReveal = StarlampOverlayRenderer.easeOutCubic(a.winnerCardT());
        if (winReveal > 0.01f) {
            int winLayer =
                    StarlampDraw.saveLayerAlpha(
                            c,
                            Rect.makeXYWH(leftX - 16f, bodyY - 16f, leftW + 32f, bodyH + 40f),
                            winReveal);
            c.save();
            drawChampionShowcaseCard(
                    c,
                    d,
                    glass,
                    leftX,
                    bodyY,
                    leftW,
                    bodyH,
                    winner,
                    safeWinCard,
                    Math.max(1, totalRounds),
                    safeDuration);
            c.restore();
            c.restoreToCount(winLayer);
        }

        // --- Right Column: Staggered Ranking Rows + Final Card Keepsake Strip ---
        float rightX = leftX + leftW + COL_GAP;
        float rightW = w - PAD_X - (rightX - x);
        d.drawTextLeft(c, "席位战报", rightX + 2f, bodyY + 14f, 12.5f, true, StarlampDraw.INK_PRIMARY);
        d.drawTextRight(
                c,
                "终盘余牌",
                rightX + rightW - 2f,
                bodyY + 14f,
                11f,
                false,
                false,
                StarlampDraw.INK_MUTED);

        float rowY = bodyY + 26f;
        float rowH = 54f;
        float rowGap = 9f;
        for (int i = 0; i < Math.min(4, entries.size()); i++) {
            float rt =
                    (a.rowEnterT() != null && i < a.rowEnterT().length)
                            ? StarlampOverlayRenderer.easeOutCubic(a.rowEnterT()[i])
                            : 1f;
            if (rt > 0.01f) {
                float rSlide = (1f - rt) * 12f;
                int rowLayer =
                        StarlampDraw.saveLayerAlpha(
                                c,
                                Rect.makeXYWH(rightX - 8f, rowY - 8f, rightW + 16f, rowH + 26f),
                                rt);
                c.save();
                c.translate(0f, rSlide);
                drawResultRankingRow(c, d, glass, rightX, rowY, rightW, rowH, entries.get(i));
                c.restore();
                c.restoreToCount(rowLayer);
            }
            rowY += rowH + rowGap;
        }

        // Bottom Final Winning Card Keepsake Strip
        float stripH = 58f;
        float stripY = bodyY + bodyH - stripH;
        float stripReveal = StarlampOverlayRenderer.easeOutCubic(a.stripEnterT());
        if (stripReveal > 0.01f) {
            int stripLayer =
                    StarlampDraw.saveLayerAlpha(
                            c,
                            Rect.makeXYWH(rightX - 8f, stripY - 8f, rightW + 16f, stripH + 26f),
                            stripReveal);
            c.save();
            c.translate(0f, (1f - stripReveal) * 10f);
            drawFinalCardStrip(c, d, glass, rightX, stripY, rightW, stripH, winner, safeWinCard);
            c.restore();
            c.restoreToCount(stripLayer);
        }

        // --- Footer Bar ---
        float footY = y + FOOTER_Y;
        d.drawDividerH(c, x + PAD_X, x + w - PAD_X, footY, StarlampDraw.HAIRLINE_DIVIDER);
        d.drawTextLeft(
                c,
                "留在牌桌可直接再开一局，保留当前玩家与牌友席位",
                x + PAD_X,
                footY + 37f,
                11.5f,
                false,
                StarlampDraw.INK_MUTED);

        Rect leaveRect = resultLeaveRect(x, y);
        drawSecondaryGlassButton(c, d, glass, leaveRect, "离开牌桌", a.leaveHover());

        Rect againRect = resultAgainRect(x, y);
        if (viewerIsHost) {
            drawPrimaryGlassButton(c, d, glass, againRect, "再来一局", a.rematchHover());
        } else {
            drawWaitingPlaque(c, d, glass, againRect, "等待房主再开", 0f);
        }

        c.restore();
        c.restoreToCount(layer);
    }

    // =========================================================================
    // Shared HUB Winter Station Frosted Shell & Header Controls
    // =========================================================================

    private static void drawFolioShell(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            float w,
            float h,
            String title,
            String subtitle,
            boolean warmCelebrationGlow,
            float closeHover) {
        glass.drawFrostedSurface(
                c, x, y, w, h, StarlampDraw.R_FOLIO_SHELL, GlassPreset.FOLIO_SHELL);

        // Restrained internal atmospheric wash clipped strictly to outer shell
        c.save();
        c.clipRRect(
                RRect.makeXYWH(x, y, w, h, StarlampDraw.R_FOLIO_SHELL), ClipMode.INTERSECT, true);
        if (warmCelebrationGlow) {
            d.drawGlowCircle(c, x + 165f, y + 92f, 250f, 0x18E4C98E, 0x00000000);
        } else {
            d.drawGlowCircle(c, x + 120f, y + 48f, 220f, 0x128EC5E0, 0x00000000);
            d.drawGlowCircle(c, x + w - 95f, y + h - 48f, 210f, 0x0EE4C98E, 0x00000000);
        }
        c.restore();

        // Refined Starlamp emblem badge (38x38, R = R_BUTTON)
        float ex = x + PAD_X;
        float ey = y + 22f;
        glass.drawFrostedSurface(
                c, ex, ey, 38f, 38f, StarlampDraw.R_BUTTON, GlassPreset.SUB_CARD_GOLD);
        d.drawIconStarlamp(c, ex + 19f, ey + 19f, 12.5f, StarlampDraw.ACCENT_GOLD, 0xFFFFF8E6);

        // Clean 2-line Chinese header hierarchy (zero redundant English eyebrow)
        float tx = ex + 50f;
        d.drawTextLeft(c, title, tx, y + 39f, 20f, true, StarlampDraw.INK_PRIMARY);
        d.drawTextLeft(c, subtitle, tx, y + 58f, 12f, false, StarlampDraw.INK_MUTED);

        // Circular frosted close button
        float ch = clamp01(closeHover);
        float cx = folioCloseCenterX(x);
        float cy = folioCloseCenterY(y) - 1.0f * ch;
        int closeRim = StarlampDraw.lerpColor(0x40C4D7E8, 0xBBE4C98E, ch);
        int closeInk = StarlampDraw.lerpColor(StarlampDraw.INK_SECONDARY, 0xFFFFFFFF, ch);
        glass.drawFrostedCircle(
                c, cx, cy, CLOSE_RADIUS, GlassPreset.BUTTON_SECONDARY, ch, 0f, closeRim);
        d.drawIconCloseX(c, cx, cy, 9.5f, closeInk, 1.55f);

        // Full-width crisp 1px HUB header divider
        d.drawDividerH(c, x + PAD_X, x + w - PAD_X, y + HEADER_H, StarlampDraw.HAIRLINE_DIVIDER);
    }

    private static void drawLobbyReadinessPill(
            Canvas c, StarlampDraw d, StarlampGlass glass, float x, float y, int occupiedCount) {
        String label = occupiedCount + "/4 已就绪";
        float pillH = 28f;
        float pillW = d.measureText(label, 11.5f, true, false) + 32f;
        float pillX = folioCloseCenterX(x) - CLOSE_RADIUS - 12f - pillW;
        float pillY = folioCloseCenterY(y) - pillH * 0.5f;
        boolean ready = occupiedCount >= 2;
        int border = ready ? 0x529AC7AC : 0x48E4C98E;

        glass.drawFrostedSurface(
                c,
                pillX,
                pillY,
                pillW,
                pillH,
                StarlampDraw.pillRadius(pillH),
                GlassPreset.SUB_CARD,
                0f,
                0f,
                border);
        c.drawCircle(
                pillX + 13f,
                pillY + pillH * 0.5f,
                3.2f,
                d.fill(ready ? StarlampDraw.ACCENT_JADE : StarlampDraw.ACCENT_GOLD));
        d.drawTextLeft(c, label, pillX + 22f, pillY + 18f, 11.5f, true, StarlampDraw.INK_PRIMARY);
    }

    private static void drawResultMetaPill(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            int totalRounds,
            String durationText) {
        String label = "第 " + totalRounds + " 轮 · " + durationText;
        float pillH = 28f;
        float pillW = d.measureText(label, 11.5f, false, false) + 34f;
        float pillX = folioCloseCenterX(x) - CLOSE_RADIUS - 12f - pillW;
        float pillY = folioCloseCenterY(y) - pillH * 0.5f;

        glass.drawFrostedSurface(
                c,
                pillX,
                pillY,
                pillW,
                pillH,
                StarlampDraw.pillRadius(pillH),
                GlassPreset.SUB_CARD,
                0f,
                0f,
                0x48E4C98E);
        d.drawIconClock(c, pillX + 14f, pillY + pillH * 0.5f, 5.2f, StarlampDraw.ACCENT_GOLD, 1.2f);
        d.drawTextLeft(
                c, label, pillX + 25f, pillY + 18f, 11.5f, false, StarlampDraw.INK_SECONDARY);
    }

    // =========================================================================
    // Lobby Left Column: Uncluttered Octagonal Tabletop Preview Diagram
    // =========================================================================

    private static void drawTableTopDiagram(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float cx,
            float cy,
            List<LobbySeat> seats,
            LobbyAnimState anim) {
        float orbitR = 76f;

        // Clean continuous hairline seat ring (zero dashed clutter)
        c.drawCircle(cx, cy, orbitR, d.stroke(0x308EC5E0, 1.1f));
        // Two restrained CCW directional cues along the orbit
        d.drawIconDirectionArc(c, cx, cy, orbitR, -32f, 24f, true, 0x608EC5E0, 1.2f);
        d.drawIconDirectionArc(c, cx, cy, orbitR, 148f, 24f, true, 0x608EC5E0, 1.2f);

        // Clean octagonal card table centerpiece
        float outerR = 45f;
        float feltR = 37f;
        d.fillShadowRRect(
                c,
                cx - outerR,
                cy - outerR,
                outerR * 2f,
                outerR * 2f,
                22f,
                0f,
                6f,
                12f,
                0x58040A14);
        drawRegularOctagon(c, d, cx, cy, outerR, 0xFF3E352E, 0x80E4C98E, 1.45f);
        drawRegularOctagon(c, d, cx, cy, feltR, 0xFF264968, 0x668EC5E0, 1.05f);
        d.drawIconStarlamp(c, cx, cy, 13.5f, StarlampDraw.ACCENT_GOLD, 0xFFFFF8E6);

        int[] angles = {-90, 0, 90, 180};
        for (int i = 0; i < Math.min(4, seats.size()); i++) {
            LobbySeat s = seats.get(i);
            LobbySeat prev =
                    (anim.prevSeats() != null && i < anim.prevSeats().length)
                            ? anim.prevSeats()[i]
                            : null;
            float pop =
                    (anim.seatPopT() != null && i < anim.seatPopT().length)
                            ? clamp01(anim.seatPopT()[i])
                            : 1f;
            double rad = Math.toRadians(angles[i]);
            float sx = cx + (float) Math.cos(rad) * orbitR;
            float sy = cy + (float) Math.sin(rad) * orbitR;

            if (!s.occupied() || pop < 0.99f) {
                glass.drawFrostedCircle(c, sx, sy, 15.5f, GlassPreset.SUB_CARD_RECESSED);
                String slotChar =
                        (s.slotLabel() != null && !s.slotLabel().isEmpty()) ? s.slotLabel() : "空";
                d.drawTextCentered(
                        c, slotChar, sx, sy, 10.5f, false, false, StarlampDraw.INK_SUBTLE);
            }

            LobbySeat renderSeat =
                    s.occupied()
                            ? s
                            : ((prev != null && prev.occupied() && pop < 0.99f) ? prev : null);
            if (renderSeat != null) {
                float vis = s.occupied() ? pop : (1f - StarlampOverlayRenderer.easeOutCubic(pop));
                float sc =
                        s.occupied()
                                ? (0.58f + 0.42f * StarlampOverlayRenderer.easeOutBack(vis))
                                : (0.68f + 0.32f * vis);
                int save =
                        StarlampDraw.saveLayerAlpha(
                                c,
                                Rect.makeXYWH(sx - 46f, sy - 42f, 92f, 86f),
                                clamp01(vis * 1.4f));
                c.save();
                c.translate(sx, sy);
                c.scale(sc, sc);
                c.translate(-sx, -sy);

                int ring =
                        renderSeat.isHost()
                                ? StarlampDraw.ACCENT_GOLD
                                : (renderSeat.isAi()
                                        ? StarlampDraw.ACCENT_JADE
                                        : StarlampDraw.ACCENT_ICE);
                c.drawCircle(sx, sy, 17.5f, d.fill(0xFF14212E));
                drawPixelAvatarCircle(
                        c, d, sx, sy, 14.5f, renderSeat.avatar(), renderSeat.skinHead());
                c.drawCircle(sx, sy, 16f, d.stroke(ring, 1.55f));

                String shortName = ellipsize(d, renderSeat.name(), 10f, true, 64f);
                float labelY = (i == 0) ? (sy - 24f) : (sy + 26f);
                d.drawTextCentered(
                        c, shortName, sx, labelY, 10f, true, false, StarlampDraw.INK_PRIMARY);

                c.restore();
                c.restoreToCount(save);
            }
        }
    }

    private static void drawRegularOctagon(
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
            try (Path path = pb.build()) {
                c.drawPath(path, d.fill(fillCol));
                c.drawPath(path, d.stroke(strokeCol, sw));
            }
        }
    }

    // =========================================================================
    // Lobby Right Column: Clean 2x2 Frosted Seat Cards
    // =========================================================================

    private static void drawLobbySeatCard(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            Rect card,
            LobbySeat seat,
            LobbySeat prevSeat,
            float popT,
            float btnHover,
            boolean viewerIsHost) {
        float x = card.getLeft();
        float y = card.getTop();
        float w = card.getWidth();
        float h = card.getHeight();

        // Draw empty recessed slot first when empty or transitioning so zero flicker occurs
        if (!seat.occupied() || popT < 0.99f) {
            drawEmptyLobbySlot(c, d, glass, card, seat, btnHover, viewerIsHost);
        }

        // Smooth fade-out of previous occupant when removed
        if (!seat.occupied() && prevSeat != null && prevSeat.occupied() && popT < 0.99f) {
            float outT = 1f - StarlampOverlayRenderer.easeOutCubic(popT);
            float lift = outT - 1;
            int save =
                    StarlampDraw.saveLayerAlpha(
                            c, Rect.makeXYWH(x - 10f, y - 10f, w + 20f, h + 20f), outT);
            c.save();
            c.translate(0, 10 * lift);
            drawOccupiedLobbySlot(c, d, glass, card, prevSeat, 0f, viewerIsHost);
            c.restore();
            c.restoreToCount(save);
            return;
        }

        if (seat.occupied()) {
            float lift = 1 - StarlampOverlayRenderer.easeOutBack(popT);
            float alpha = clamp01(popT * 1.4f);
            int save =
                    StarlampDraw.saveLayerAlpha(
                            c, Rect.makeXYWH(x - 12f, y - 12f, w + 24f, h + 24f), alpha);
            c.save();
            c.translate(0, 10 * lift);
            drawOccupiedLobbySlot(c, d, glass, card, seat, btnHover, viewerIsHost);
            c.restore();
            c.restoreToCount(save);
        }
    }

    private static void drawOccupiedLobbySlot(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            Rect card,
            LobbySeat seat,
            float btnHover,
            boolean viewerIsHost) {
        float x = card.getLeft();
        float y = card.getTop();
        float w = card.getWidth();
        float h = card.getHeight();

        GlassPreset preset = seat.isHost() ? GlassPreset.SUB_CARD_GOLD : GlassPreset.SUB_CARD;
        glass.drawFrostedSurface(c, x, y, w, h, StarlampDraw.R_SUB_CARD, preset);

        // Subtle direction label top-right
        d.drawTextRight(
                c,
                seat.seatTitle(),
                x + w - 15f,
                y + 22f,
                10.5f,
                false,
                false,
                StarlampDraw.INK_SUBTLE);

        // Pixel avatar (44x44, concentric R = R_AVATAR)
        float avX = x + 16f;
        float avY = y + 22f;
        drawPixelAvatarSquare(
                c, d, avX, avY, 44f, StarlampDraw.R_AVATAR, seat.avatar(), seat.skinHead());
        int avRim = seat.isHost() ? 0xCCE4C98E : (seat.isAi() ? 0x709AC7AC : 0x60C4D7E8);
        d.strokeRRect(c, avX, avY, 44f, 44f, StarlampDraw.R_AVATAR, avRim, 1.05f);

        // Name + restrained inline role tag
        float tx = avX + 56f;
        float badgeW = seat.isHost() ? 36f : (seat.isAi() ? 26f : 0f);
        float maxNameW = (x + w - 46f) - tx - (badgeW > 0f ? (badgeW + 8f) : 0f);
        String displayName = ellipsize(d, seat.name(), 15f, true, Math.max(48f, maxNameW));
        d.drawTextLeft(c, displayName, tx, y + 40f, 15f, true, StarlampDraw.INK_PRIMARY);

        float nw = d.measureText(displayName, 15f, true, false);
        if (seat.isHost()) {
            drawCompactTag(
                    c,
                    d,
                    tx + nw + 7f,
                    y + 26f,
                    34f,
                    18f,
                    "房主",
                    0x2BE4C98E,
                    0x6CE4C98E,
                    StarlampDraw.ACCENT_GOLD);
        } else if (seat.isAi()) {
            drawCompactTag(
                    c,
                    d,
                    tx + nw + 7f,
                    y + 26f,
                    25f,
                    18f,
                    "AI",
                    0x249AC7AC,
                    0x5C9AC7AC,
                    StarlampDraw.ACCENT_JADE);
        }

        String roleLine =
                ellipsize(d, seat.roleTag(), 11.5f, false, Math.max(60f, (x + w - 16f) - tx));
        d.drawTextLeft(c, roleLine, tx, y + 60f, 11.5f, false, StarlampDraw.INK_MUTED);

        // Card footer row
        float footY = y + h - 44f;
        d.drawDividerH(c, x + 14f, x + w - 14f, footY, StarlampDraw.HAIRLINE_DIVIDER);
        float rowMidY = footY + 22f;

        c.drawCircle(x + 21f, rowMidY, 3.0f, d.fill(StarlampDraw.ACCENT_JADE));
        String statusText = seat.isAi() ? "牌友就绪" : (seat.isHost() ? "已就绪 · 开局控制" : "已就绪");
        d.drawTextLeft(
                c, statusText, x + 30f, rowMidY + 4f, 11f, false, StarlampDraw.INK_SECONDARY);

        if (seat.isAi() && viewerIsHost) {
            float hv = clamp01(btnHover);
            float bx = x + w - REMOVE_AI_BTN_W - 14f;
            float by = y + h - REMOVE_AI_BTN_H - 9f - 1.2f * hv;
            glass.drawFrostedSurface(
                    c,
                    bx,
                    by,
                    REMOVE_AI_BTN_W,
                    REMOVE_AI_BTN_H,
                    StarlampDraw.R_BUTTON,
                    GlassPreset.BUTTON_DANGER,
                    hv,
                    0f);
            d.drawTextCentered(
                    c,
                    "移除",
                    bx + REMOVE_AI_BTN_W * 0.5f,
                    by + REMOVE_AI_BTN_H * 0.5f,
                    11.5f,
                    true,
                    false,
                    GlassPreset.BUTTON_DANGER.inkColor(hv));
        }
    }

    private static void drawEmptyLobbySlot(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            Rect card,
            LobbySeat seat,
            float btnHover,
            boolean viewerIsHost) {
        float x = card.getLeft();
        float y = card.getTop();
        float w = card.getWidth();
        float h = card.getHeight();
        float cx = x + w * 0.5f;

        glass.drawFrostedSurface(
                c, x, y, w, h, StarlampDraw.R_SUB_CARD, GlassPreset.SUB_CARD_RECESSED);

        d.drawTextRight(
                c,
                seat.seatTitle(),
                x + w - 15f,
                y + 22f,
                10.5f,
                false,
                false,
                StarlampDraw.INK_SUBTLE);

        if (viewerIsHost) {
            d.drawTextCentered(c, "虚位以待", cx, y + 52f, 12.5f, false, false, StarlampDraw.INK_MUTED);

            float hv = clamp01(btnHover);
            float bx = cx - ADD_AI_BTN_W * 0.5f;
            float by = y + ADD_AI_BTN_TOP_OFFSET - 1.4f * hv;
            int rim = StarlampDraw.lerpColor(0x4AA8C0D6, 0x99E4C98E, hv);
            glass.drawFrostedSurface(
                    c,
                    bx,
                    by,
                    ADD_AI_BTN_W,
                    ADD_AI_BTN_H,
                    StarlampDraw.R_BUTTON,
                    GlassPreset.BUTTON_SECONDARY,
                    hv,
                    0f,
                    rim);

            int iconCol = StarlampDraw.lerpColor(StarlampDraw.ACCENT_GOLD, 0xFFFFF4D6, hv);
            int txtCol = StarlampDraw.lerpColor(StarlampDraw.INK_PRIMARY, 0xFFFFFFFF, hv);
            float labelW = d.measureText("添加 AI", 12f, true, false);
            float groupW = 10f + 7f + labelW;
            float gx = cx - groupW * 0.5f;
            float gy = by + ADD_AI_BTN_H * 0.5f;
            d.drawIconPlus(c, gx + 4.5f, gy, 8.5f, iconCol, 1.55f);
            d.drawTextLeft(c, "添加 AI", gx + 16f, gy + 4.2f, 12f, true, txtCol);
        } else {
            d.drawIconStarlamp(c, cx, y + 54f, 10f, 0x558EC5E0, 0x66DCEBFF);
            d.drawTextCentered(
                    c, "虚位以待", cx, y + 86f, 13f, true, false, StarlampDraw.INK_SECONDARY);
            d.drawTextCentered(
                    c, "等待旅人落座或房主补位", cx, y + 109f, 11f, false, false, StarlampDraw.INK_SUBTLE);
        }
    }

    // =========================================================================
    // Result Folio Left & Right Components
    // =========================================================================

    private static void drawChampionShowcaseCard(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            float w,
            float h,
            ResultEntry winner,
            StarlampCard winningCard,
            int totalRounds,
            String durationText) {
        glass.drawFrostedSurface(c, x, y, w, h, StarlampDraw.R_SUB_CARD, GlassPreset.SUB_CARD_GOLD);

        float cx = x + w * 0.5f;

        // Single restrained champagne-gold radial halo (zero wireframe circles or corner brackets)
        c.save();
        c.clipRRect(RRect.makeXYWH(x, y, w, h, StarlampDraw.R_SUB_CARD), ClipMode.INTERSECT, true);
        d.drawGlowCircle(c, cx, y + 116f, 130f, 0x26E4C98E, 0x00E4C98E);
        c.restore();

        // Top Champion Pill
        float pillW = 104f;
        float pillH = 24f;
        float pillX = cx - pillW * 0.5f;
        float pillY = y + 20f;
        d.fillRRect(c, pillX, pillY, pillW, pillH, StarlampDraw.pillRadius(pillH), 0x36E4C98E);
        d.strokeRRect(
                c, pillX, pillY, pillW, pillH, StarlampDraw.pillRadius(pillH), 0x6EE4C98E, 1.0f);
        d.drawIconCrown(c, pillX + 20f, pillY + pillH * 0.5f, 11f, StarlampDraw.ACCENT_GOLD);
        d.drawTextLeft(c, "本局冠军", pillX + 32f, pillY + 16f, 11.5f, true, StarlampDraw.ACCENT_GOLD);

        // Champion Portrait with softly fanned winning cards behind
        float pCy = y + (championY() - BODY_Y);
        c.save();
        StarlampDraw.rotateAround(c, -17f, cx - 36f, pCy + 8f);
        StarlampCardArt.drawCard(
                c,
                d,
                StarlampCard.wild(StarlampCard.CardKind.WILD_COLOR),
                cx - 64f,
                pCy - 28f,
                44f,
                63f,
                true,
                false);
        c.restore();
        c.save();
        StarlampDraw.rotateAround(c, 17f, cx + 36f, pCy + 8f);
        StarlampCardArt.drawCard(c, d, winningCard, cx + 20f, pCy - 28f, 44f, 63f, true, false);
        c.restore();

        // Champion pixel avatar (68x68, R = R_CHAMPION_AVATAR = 12f) in gilded frame
        d.fillShadowRRect(c, cx - 37f, pCy - 37f, 74f, 74f, 14f, 0f, 6f, 14f, 0x66040A14);
        d.fillLinearRRect(
                c,
                cx - 37f,
                pCy - 37f,
                74f,
                74f,
                14f,
                cx - 37f,
                pCy - 37f,
                cx + 37f,
                pCy + 37f,
                new int[] {0xFFF3DE9F, 0xFFB88E46},
                new float[] {0f, 1f});
        drawPixelAvatarSquare(
                c,
                d,
                cx - 34f,
                pCy - 34f,
                68f,
                StarlampDraw.R_CHAMPION_AVATAR,
                winner.avatar(),
                winner.skinHead());
        d.strokeRRect(
                c, cx - 34f, pCy - 34f, 68f, 68f, StarlampDraw.R_CHAMPION_AVATAR, 0x55FFFFFF, 1.0f);

        // Crown emblem crest at top of portrait frame
        c.drawCircle(cx, pCy - 37f, 11f, d.fill(0xFF1A2835));
        c.drawCircle(cx, pCy - 37f, 11f, d.stroke(StarlampDraw.ACCENT_GOLD, 1.3f));
        d.drawIconCrown(c, cx, pCy - 36.5f, 11f, StarlampDraw.ACCENT_GOLD_ACTIVE);

        // Champion Name & Caption
        String champName = ellipsize(d, winner.name(), 20f, true, w - 36f);
        d.drawTextCentered(c, champName, cx, y + 194f, 20f, true, false, StarlampDraw.INK_PRIMARY);
        d.drawTextCentered(
                c,
                "率先清空全部手牌 · 赢得本局星灯",
                cx,
                y + 219f,
                11.5f,
                false,
                false,
                StarlampDraw.ACCENT_GOLD_DIM);

        // 3-Column Key Match Stats
        float statY = y + 250f;
        d.drawDividerH(c, x + 18f, x + w - 18f, statY, StarlampDraw.HAIRLINE_GOLD);
        String[][] stats = {
            {"终盘余牌", "0 张"},
            {"总回合", totalRounds + " 轮"},
            {"用时", durationText}
        };
        float colW = (w - 32f) / 3f;
        for (int i = 0; i < 3; i++) {
            float scx = x + 16f + colW * i + colW * 0.5f;
            if (i > 0) {
                float dx = x + 16f + colW * i;
                c.drawLine(dx, statY + 16f, dx, y + h - 18f, d.stroke(0x20C4D7E8, 0.9f));
            }
            d.drawTextCentered(
                    c, stats[i][0], scx, statY + 26f, 10.5f, false, false, StarlampDraw.INK_MUTED);
            d.drawTextCentered(
                    c, stats[i][1], scx, statY + 54f, 15.5f, true, true, StarlampDraw.INK_PRIMARY);
        }
    }

    private static void drawResultRankingRow(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            float w,
            float h,
            ResultEntry e) {
        boolean first = (e.rank() == 1);
        glass.drawFrostedSurface(
                c,
                x,
                y,
                w,
                h,
                StarlampDraw.R_SUB_CARD,
                first ? GlassPreset.SUB_CARD_GOLD : GlassPreset.SUB_CARD);

        if (first) {
            d.drawLeftAccentSpine(
                    c, x, y, w, h, StarlampDraw.R_SUB_CARD, 3.0f, StarlampDraw.ACCENT_GOLD);
        }

        int rankCol =
                switch (e.rank()) {
                    case 1 -> StarlampDraw.ACCENT_GOLD;
                    case 2 -> StarlampDraw.INK_SECONDARY;
                    case 3 -> 0xFFD2A37E;
                    default -> StarlampDraw.INK_MUTED;
                };
        d.drawInkCentered(
                c,
                String.format("%02d", e.rank()),
                x + 26f,
                y + h * 0.5f,
                15.5f,
                true,
                true,
                rankCol);

        float avY = y + (h - 34f) * 0.5f;
        drawPixelAvatarSquare(
                c, d, x + 48f, avY, 34f, StarlampDraw.R_AVATAR, e.avatar(), e.skinHead());
        d.strokeRRect(
                c,
                x + 48f,
                avY,
                34f,
                34f,
                StarlampDraw.R_AVATAR,
                first ? 0xCCE4C98E : 0x4CC4D7E8,
                1.0f);

        float tx = x + 94f;
        float rightReserved = (e.remainingCards() == 0) ? 104f : 124f;
        float tagW = e.isHost() ? 36f : (e.isAi() ? 26f : 0f);
        float maxNameW = (x + w - rightReserved) - tx - (tagW > 0f ? (tagW + 8f) : 0f);
        String name = ellipsize(d, e.name(), 14f, true, Math.max(56f, maxNameW));
        d.drawTextLeft(c, name, tx, y + 25f, 14f, true, StarlampDraw.INK_PRIMARY);

        float nw = d.measureText(name, 14f, true, false);
        if (e.isHost()) {
            drawCompactTag(
                    c,
                    d,
                    tx + nw + 7f,
                    y + 12f,
                    32f,
                    16f,
                    "房主",
                    0x2BE4C98E,
                    0x68E4C98E,
                    StarlampDraw.ACCENT_GOLD);
        } else if (e.isAi()) {
            drawCompactTag(
                    c,
                    d,
                    tx + nw + 7f,
                    y + 12f,
                    24f,
                    16f,
                    "AI",
                    0x249AC7AC,
                    0x5C9AC7AC,
                    StarlampDraw.ACCENT_JADE);
        }

        String note =
                ellipsize(d, e.note(), 11f, false, Math.max(70f, (x + w - rightReserved) - tx));
        d.drawTextLeft(
                c,
                note,
                tx,
                y + 44f,
                11f,
                false,
                first ? StarlampDraw.ACCENT_GOLD_DIM : StarlampDraw.INK_MUTED);

        if (e.remainingCards() == 0) {
            d.drawTextRight(
                    c,
                    "清空手牌",
                    x + w - 16f,
                    y + h * 0.5f + 4.5f,
                    12f,
                    true,
                    false,
                    StarlampDraw.ACCENT_GOLD);
            float cw = d.measureText("清空手牌", 12f, true, false);
            d.drawIconCheck(
                    c, x + w - 16f - cw - 11f, y + h * 0.5f, 9.5f, StarlampDraw.ACCENT_GOLD, 1.6f);
        } else {
            String rem = "剩 " + e.remainingCards() + " 张";
            d.drawTextRight(
                    c,
                    rem,
                    x + w - 16f,
                    y + h * 0.5f + 4.5f,
                    12f,
                    true,
                    false,
                    StarlampDraw.INK_SECONDARY);
            float rw = d.measureText(rem, 12f, true, false);
            drawMiniCardFan(
                    c, d, x + w - 16f - rw - 16f, y + h * 0.5f, Math.min(4, e.remainingCards()));
        }
    }

    private static void drawFinalCardStrip(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            float w,
            float h,
            ResultEntry winner,
            StarlampCard winningCard) {
        glass.drawFrostedSurface(c, x, y, w, h, StarlampDraw.R_SUB_CARD, GlassPreset.SUB_CARD);

        StarlampCardArt.drawCard(c, d, winningCard, x + 14f, y + 7.5f, 30f, 43f, true, false);

        float tx = x + 56f;
        d.drawTextLeft(c, "终局落牌", tx, y + 23f, 10.5f, true, StarlampDraw.ACCENT_GOLD_DIM);
        String summary =
                ellipsize(
                        d,
                        winner.name() + " 打出「" + winningCard.displayName() + "」清空手牌",
                        12.5f,
                        false,
                        w - 110f);
        d.drawTextLeft(c, summary, tx, y + 43f, 12.5f, false, StarlampDraw.INK_PRIMARY);

        d.drawIconStarlamp(c, x + w - 28f, y + h * 0.5f, 11.5f, 0x88E4C98E, 0xB8FFF6DC);
    }

    private static void drawMiniCardFan(
            Canvas c, StarlampDraw d, float rightX, float cy, int count) {
        for (int i = 0; i < count; i++) {
            float cx = rightX - (count - 1 - i) * 7f;
            d.fillRRect(c, cx - 5.5f, cy - 8.5f, 11f, 17f, 2.2f, 0xFF233856);
            d.strokeRRect(c, cx - 5.5f, cy - 8.5f, 11f, 17f, 2.2f, 0xB8E4D8BE, 0.95f);
            d.drawStarSparkle(c, cx, cy, 2.3f, 0.8f, StarlampDraw.ACCENT_GOLD);
        }
    }

    // =========================================================================
    // HUB Frosted Buttons, Tags & Waiting Plaques
    // =========================================================================

    private static void drawCompactTag(
            Canvas c,
            StarlampDraw d,
            float x,
            float y,
            float w,
            float h,
            String text,
            int bg,
            int border,
            int ink) {
        d.fillRRect(c, x, y, w, h, StarlampDraw.R_TAG, bg);
        d.strokeRRect(c, x, y, w, h, StarlampDraw.R_TAG, border, 0.9f);
        d.drawTextCentered(c, text, x + w * 0.5f, y + h * 0.5f, 9.5f, true, false, ink);
    }

    private static void drawPrimaryGlassButton(
            Canvas c, StarlampDraw d, StarlampGlass glass, Rect r, String label, float hoverT) {
        float t = clamp01(hoverT);
        float by = r.getTop() - 1.5f * t;
        glass.drawFrostedSurface(
                c,
                r.getLeft(),
                by,
                r.getWidth(),
                r.getHeight(),
                StarlampDraw.R_BUTTON,
                GlassPreset.BUTTON_PRIMARY,
                t,
                0f);
        float tw = d.measureText(label, 12.8f, true, false);
        float groupW = 12f + 6f + tw;
        float gx = r.getLeft() + (r.getWidth() - groupW) * 0.5f;
        float gy = by + r.getHeight() * 0.5f;
        d.drawStarSparkle(c, gx + 5.5f, gy, 4.6f + 0.5f * t, 1.6f, 0xFF7A5B2A);
        d.drawTextLeft(
                c, label, gx + 17f, gy + 4.6f, 12.8f, true, GlassPreset.BUTTON_PRIMARY.inkColor(t));
    }

    private static void drawSecondaryGlassButton(
            Canvas c, StarlampDraw d, StarlampGlass glass, Rect r, String label, float hoverT) {
        float t = clamp01(hoverT);
        float by = r.getTop() - 1.3f * t;
        glass.drawFrostedSurface(
                c,
                r.getLeft(),
                by,
                r.getWidth(),
                r.getHeight(),
                StarlampDraw.R_BUTTON,
                GlassPreset.BUTTON_SECONDARY,
                t,
                0f);
        d.drawTextCentered(
                c,
                label,
                r.getLeft() + r.getWidth() * 0.5f,
                by + r.getHeight() * 0.5f,
                12.5f,
                true,
                false,
                GlassPreset.BUTTON_SECONDARY.inkColor(t));
    }

    private static void drawDisabledGlassButton(
            Canvas c, StarlampDraw d, StarlampGlass glass, Rect r, String label) {
        glass.drawFrostedSurface(
                c,
                r.getLeft(),
                r.getTop(),
                r.getWidth(),
                r.getHeight(),
                StarlampDraw.R_BUTTON,
                GlassPreset.BUTTON_DISABLED);
        d.drawTextCentered(
                c,
                label,
                r.getLeft() + r.getWidth() * 0.5f,
                r.getTop() + r.getHeight() * 0.5f,
                12f,
                true,
                false,
                GlassPreset.BUTTON_DISABLED.inkColor(0f));
    }

    private static void drawWaitingPlaque(
            Canvas c, StarlampDraw d, StarlampGlass glass, Rect r, String label, float pulseSec) {
        glass.drawFrostedSurface(
                c,
                r.getLeft(),
                r.getTop(),
                r.getWidth(),
                r.getHeight(),
                StarlampDraw.R_BUTTON,
                GlassPreset.SUB_CARD,
                0f,
                0f,
                0x3EA8C0D6);
        float pulse = 0.55f + 0.45f * (float) Math.sin(pulseSec * 2.6f);
        float tw = d.measureText(label, 12f, true, false);
        float groupW = 8f + 8f + tw;
        float gx = r.getLeft() + (r.getWidth() - groupW) * 0.5f;
        float gy = r.getTop() + r.getHeight() * 0.5f;
        c.drawCircle(
                gx + 3.5f,
                gy,
                3.0f + 0.5f * pulse,
                d.fill(StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD, 0.50f + 0.50f * pulse)));
        d.drawTextLeft(c, label, gx + 15f, gy + 4.3f, 12f, true, StarlampDraw.INK_SECONDARY);
    }

    // =========================================================================
    // Crisp Pixel Avatars (Real MC Skin Head + 8x8 Pixel Fallback)
    // =========================================================================

    private static void drawPixelAvatarCircle(
            Canvas c,
            StarlampDraw d,
            float cx,
            float cy,
            float radius,
            AvatarKind kind,
            Image skinHead) {
        float size = radius * 2f;
        drawPixelAvatarSquare(c, d, cx - radius, cy - radius, size, radius, kind, skinHead);
    }

    private static void drawPixelAvatarSquare(
            Canvas c,
            StarlampDraw d,
            float x,
            float y,
            float size,
            float radius,
            AvatarKind kind,
            Image skinHead) {
        c.save();
        c.clipRRect(RRect.makeXYWH(x, y, size, size, radius), ClipMode.INTERSECT, true);
        // Resource reloads may retire a skin while the previous seat is still fading.
        if (skinHead != null && !skinHead.isClosed()) {
            c.drawImageRect(
                    skinHead,
                    Rect.makeWH(skinHead.getWidth(), skinHead.getHeight()),
                    Rect.makeXYWH(x, y, size, size),
                    SamplingMode.DEFAULT,
                    null,
                    false);
        } else {
            drawPixelAvatarGrid(c, d, x, y, size / 8f, kind != null ? kind : AvatarKind.AI_OWL);
        }
        c.restore();
    }

    private static void drawPixelAvatarGrid(
            Canvas c, StarlampDraw d, float left, float top, float cell, AvatarKind kind) {
        switch (kind) {
            case PLAYER_RABBIT -> {
                fillGrid(c, d, left, top, cell, 0, 0, 8, 8, 0xFFF5D8C2);
                fillGrid(c, d, left, top, cell, 0, 0, 8, 2, 0xFF4D352B);
                fillGrid(c, d, left, top, cell, 0, 2, 1, 3, 0xFF4D352B);
                fillGrid(c, d, left, top, cell, 7, 2, 1, 3, 0xFF4D352B);
                fillGrid(c, d, left, top, cell, 2, 1, 1, 1, 0xFF6B4B3E);
                fillGrid(c, d, left, top, cell, 1, 4, 1, 1, 0xFF2B3552);
                fillGrid(c, d, left, top, cell, 2, 4, 1, 1, 0xFF4B6FA8);
                fillGrid(c, d, left, top, cell, 5, 4, 1, 1, 0xFF4B6FA8);
                fillGrid(c, d, left, top, cell, 6, 4, 1, 1, 0xFF2B3552);
                fillGrid(c, d, left, top, cell, 1, 5, 1, 1, 0xFFF0A6A0);
                fillGrid(c, d, left, top, cell, 6, 5, 1, 1, 0xFFF0A6A0);
                fillGrid(c, d, left, top, cell, 0, 7, 8, 1, 0xFF3E7EC2);
            }
            case PLAYER_CLOUD -> {
                fillGrid(c, d, left, top, cell, 0, 0, 8, 8, 0xFFF8E0CE);
                fillGrid(c, d, left, top, cell, 0, 0, 8, 2, 0xFF7B8AB8);
                fillGrid(c, d, left, top, cell, 0, 2, 1, 4, 0xFF7B8AB8);
                fillGrid(c, d, left, top, cell, 7, 2, 1, 4, 0xFF7B8AB8);
                fillGrid(c, d, left, top, cell, 2, 4, 1, 1, 0xFF3A7D68);
                fillGrid(c, d, left, top, cell, 5, 4, 1, 1, 0xFF3A7D68);
                fillGrid(c, d, left, top, cell, 0, 7, 8, 1, 0xFF3E8C68);
            }
            case AI_OWL -> {
                fillGrid(c, d, left, top, cell, 0, 0, 8, 8, 0xFFEAF0F7);
                fillGrid(c, d, left, top, cell, 0, 0, 8, 2, 0xFF8EA2BF);
                fillGrid(c, d, left, top, cell, 1, 3, 2, 2, 0xFF23304A);
                fillGrid(c, d, left, top, cell, 5, 3, 2, 2, 0xFF23304A);
                fillGrid(c, d, left, top, cell, 2, 3, 1, 1, 0xFFE4C98E);
                fillGrid(c, d, left, top, cell, 5, 3, 1, 1, 0xFFE4C98E);
                fillGrid(c, d, left, top, cell, 3, 4, 2, 1, 0xFFD99A2E);
                fillGrid(c, d, left, top, cell, 0, 7, 8, 1, 0xFFC94F49);
            }
            case AI_FOX -> {
                fillGrid(c, d, left, top, cell, 0, 0, 8, 8, 0xFF8E99A8);
                fillGrid(c, d, left, top, cell, 0, 0, 2, 2, 0xFF4F5A6B);
                fillGrid(c, d, left, top, cell, 6, 0, 2, 2, 0xFF4F5A6B);
                fillGrid(c, d, left, top, cell, 1, 5, 6, 3, 0xFFF2ECE2);
                fillGrid(c, d, left, top, cell, 2, 4, 1, 1, 0xFF1F2433);
                fillGrid(c, d, left, top, cell, 5, 4, 1, 1, 0xFF1F2433);
                fillGrid(c, d, left, top, cell, 3, 5, 2, 1, 0xFF262D3D);
                fillGrid(c, d, left, top, cell, 0, 7, 8, 1, 0xFF3E7EC2);
            }
            case AI_SQUIRREL -> {
                fillGrid(c, d, left, top, cell, 0, 0, 8, 8, 0xFFC47A47);
                fillGrid(c, d, left, top, cell, 0, 0, 2, 2, 0xFF8C4C25);
                fillGrid(c, d, left, top, cell, 6, 0, 2, 2, 0xFF8C4C25);
                fillGrid(c, d, left, top, cell, 1, 4, 6, 3, 0xFFF5E6D3);
                fillGrid(c, d, left, top, cell, 2, 3, 1, 1, 0xFF231D1A);
                fillGrid(c, d, left, top, cell, 5, 3, 1, 1, 0xFF231D1A);
                fillGrid(c, d, left, top, cell, 3, 5, 2, 1, 0xFF6B3A24);
                fillGrid(c, d, left, top, cell, 0, 7, 8, 1, 0xFF3E8C68);
            }
            case AI_DEER -> {
                fillGrid(c, d, left, top, cell, 0, 0, 8, 8, 0xFFB8ACA0);
                fillGrid(c, d, left, top, cell, 1, 0, 1, 2, 0xFF6E5742);
                fillGrid(c, d, left, top, cell, 6, 0, 1, 2, 0xFF6E5742);
                fillGrid(c, d, left, top, cell, 2, 5, 4, 2, 0xFFF5EFE6);
                fillGrid(c, d, left, top, cell, 2, 3, 1, 1, 0xFF23293A);
                fillGrid(c, d, left, top, cell, 5, 3, 1, 1, 0xFF23293A);
                fillGrid(c, d, left, top, cell, 3, 5, 2, 1, 0xFF9C4D3B);
                fillGrid(c, d, left, top, cell, 0, 7, 8, 1, 0xFFD99A2E);
            }
        }
    }

    private static void fillGrid(
            Canvas c,
            StarlampDraw d,
            float left,
            float top,
            float cell,
            int gx,
            int gy,
            int gw,
            int gh,
            int color) {
        c.drawRect(
                Rect.makeXYWH(left + gx * cell, top + gy * cell, gw * cell, gh * cell),
                d.fill(color));
    }

    // =========================================================================
    // Text & Math Utilities
    // =========================================================================

    private static String ellipsize(
            StarlampDraw d, String text, float size, boolean bold, float maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0f) {
            return "";
        }
        if (d.measureText(text, size, bold, false) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        int len = text.length();
        while (len > 1) {
            len--;
            String candidate = text.substring(0, len) + ellipsis;
            if (d.measureText(candidate, size, bold, false) <= maxWidth) {
                return candidate;
            }
        }
        return text.substring(0, 1) + ellipsis;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}

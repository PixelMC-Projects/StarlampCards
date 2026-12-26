/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import cn.pixelmc.starlampcards.client.ui.StarlampGlass.GlassPreset;
import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;

import io.github.humbleui.skija.*;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;

import java.util.List;

/**
 * Complete 2D Skija screen overlay renderer for Starlamp Cards (星灯纸牌), aligned with PixelMC-Hub's
 * Winter Station (旅人手册·冬日驿站) frosted-glass & artisan-brass craft:
 *
 * <ul>
 *   <li>Bright, unblurred, undimmed first-person in-game HUD: top-left frosted-glass 2/3/4-seat
 *       turn compass, transparent spatial opponent tags, frosted quick-bubble trigger & gliding
 *       drawer, warm-frosted parchment speech bubbles, frosted action confirm pill & countdown
 *       ring, top-right HUB notification toasts, and bright even-arc bottom fan hand.
 *   <li>Three high-contrast black-card floating dials: 焕色罗盘, 黄铜大转盘 (+2/+0/+4/+8), 星潮 50/50 安全判定盘 —
 *       vivid readable sectors framed in HUB frosted glass & champagne brass.
 *   <li>Clean delegation of Lobby & Match Result folios and layout hitboxes to {@link
 *       StarlampFolioRenderer}.
 * </ul>
 */
public final class StarlampOverlayRenderer {
    public static final float FOLIO_W = 880f;
    public static final float FOLIO_H = 520f;

    public static final int NIGHT_PANEL = 0xE6141D33;
    public static final int NIGHT_PANEL_SOFT = 0xD81B2742;
    public static final int NIGHT_BORDER = 0x42BBD0E4;
    public static final int GOLD_BRIGHT = StarlampDraw.ACCENT_GOLD;
    public static final int GOLD_TURN = StarlampDraw.ACCENT_GOLD_ACTIVE;
    public static final int GOLD_MID = StarlampDraw.ACCENT_GOLD_DIM;
    public static final int DIAMOND_ICE = StarlampDraw.ACCENT_ICE;
    public static final int PAPER_BG = 0xF5F6F1E6;
    public static final int PAPER_BORDER = 0x88C8B898;
    public static final int INK_DARK = StarlampDraw.INK_ON_PARCHMENT;
    public static final int TEXT_LIGHT = StarlampDraw.INK_PRIMARY;
    public static final int TEXT_MUTED = StarlampDraw.INK_MUTED;

    public static final String[] QUICK_BUBBLES = {"手下留情呀", "叠起来！", "别砸我…", "转盘保佑！", "快出快出", "承让啦"};

    public enum AvatarKind {
        PLAYER_RABBIT,
        PLAYER_CLOUD,
        AI_OWL,
        AI_FOX,
        AI_SQUIRREL,
        AI_DEER
    }

    /**
     * Occupied seat entry for the dynamic top-left turn compass. Ordered clockwise starting from
     * local viewer at index 0 (rendered at bottom / 90 deg).
     */
    public record CompassSeat(
            int worldSeatIndex,
            String name,
            boolean isAi,
            AvatarKind avatar,
            Image skinHead,
            int cardCount,
            boolean activeTurn,
            String bubbleText) {
        public CompassSeat(
                String name,
                boolean isAi,
                AvatarKind avatar,
                Image skinHead,
                int cardCount,
                boolean activeTurn,
                String bubbleText) {
            this(-1, name, isAi, avatar, skinHead, cardCount, activeTurn, bubbleText);
        }

        public CompassSeat(
                String name,
                boolean isAi,
                AvatarKind avatar,
                int cardCount,
                boolean activeTurn,
                String bubbleText) {
            this(-1, name, isAi, avatar, null, cardCount, activeTurn, bubbleText);
        }
    }

    public record HudState(
            List<CompassSeat> seats,
            List<StarlampCard> hand,
            boolean[] playableMask,
            int hoveredIndex,
            CardColor activeColor,
            boolean counterClockwise,
            int pendingDrawStack,
            boolean starTideActive,
            String starTideCaster,
            boolean bubbleMenuOpen,
            int hoveredBubbleIndex) {}

    /** Animated per-card pose driven by StarlampTableScreen's spring/damping state. */
    public record RenderedHandCard(
            StarlampCard card,
            float cx,
            float cy,
            float angleDeg,
            float scale,
            float alpha,
            float hoverGlow,
            boolean dragging,
            float playReady,
            float playable,
            float wave,
            float flip) {
        public RenderedHandCard(
                StarlampCard card,
                float cx,
                float cy,
                float angleDeg,
                float scale,
                float alpha,
                float hoverGlow,
                boolean dragging,
                float playReady) {
            this(card, cx, cy, angleDeg, scale, alpha, hoverGlow, dragging, playReady, 0, 0, 1);
        }
    }

    /** Card flying from release point into the 3D table center discard pile. */
    public record FlyingCardVisual(
            StarlampCard card,
            float cx,
            float cy,
            float angleDeg,
            float scale,
            float alpha,
            float progress) {}

    /**
     * Animated speech bubble tag with smooth fade, drift, and seat spatial zone (0=Self, 1=L, 2=T,
     * 3=R).
     */
    public record BubbleVisual(
            int seatSlot,
            int relativeOffset,
            boolean activeTurn,
            String text,
            float alpha,
            float slideY) {
        public BubbleVisual(
                int seatSlot, boolean activeTurn, String text, float alpha, float slideY) {
            this(seatSlot, 0, activeTurn, text, alpha, slideY);
        }
    }

    /** Complete frame-interpolated HUD animation parameters. */
    public record HudAnimState(
            float hudEnterAlpha,
            float compassRingAngleDeg,
            boolean hasCompassRingAngle,
            int blendedSuitColor,
            float dirBlend,
            float centerBadgeScale,
            float[] seatActiveT,
            CompassSeat prevActiveSeat,
            float plaqueSwapT,
            float bubbleBtnHover,
            float bubbleMenuOpenT,
            float bubbleGlideRow,
            float bubbleGlideAlpha,
            List<BubbleVisual> activeBubbles,
            List<RenderedHandCard> renderedHand,
            List<FlyingCardVisual> flyingCards,
            float playZoneGlow,
            float rejectHintAlpha,
            String rejectHintText) {

        public static HudAnimState settled(HudState s) {
            int n = Math.max(1, s.seats().size());
            float[] activeT = new float[n];
            float ringAngle = 90f;
            boolean hasRing = false;
            for (int i = 0; i < n; i++) {
                boolean active = s.seats().get(i).activeTurn();
                activeT[i] = active ? 1f : 0f;
                if (active) {
                    ringAngle = seatCompassAngleDeg(i, n);
                    hasRing = true;
                }
            }
            int suitCol =
                    (s.activeColor() == null || s.activeColor() == CardColor.WILD)
                            ? DIAMOND_ICE
                            : s.activeColor().primary;
            List<BubbleVisual> bubbles = new java.util.ArrayList<>();
            for (int i = 0; i < s.seats().size(); i++) {
                CompassSeat cs = s.seats().get(i);
                if (cs.bubbleText() != null && !cs.bubbleText().isEmpty()) {
                    bubbles.add(
                            new BubbleVisual(i, i % 4, cs.activeTurn(), cs.bubbleText(), 1f, 0f));
                }
            }
            return new HudAnimState(
                    1f,
                    ringAngle,
                    hasRing,
                    suitCol,
                    s.counterClockwise() ? -1f : 1f,
                    1f,
                    activeT,
                    null,
                    1f,
                    0f,
                    s.bubbleMenuOpen() ? 1f : 0f,
                    Math.max(0, s.hoveredBubbleIndex()),
                    (s.bubbleMenuOpen() && s.hoveredBubbleIndex() >= 0) ? 1f : 0f,
                    bubbles,
                    List.of(),
                    List.of(),
                    0f,
                    0f,
                    "");
        }
    }

    public record LobbySeat(
            String slotLabel,
            String seatTitle,
            boolean occupied,
            boolean isHost,
            boolean isAi,
            AvatarKind avatar,
            Image skinHead,
            String name,
            String roleTag) {
        public LobbySeat(
                String slotLabel,
                String seatTitle,
                boolean occupied,
                boolean isHost,
                boolean isAi,
                AvatarKind avatar,
                String name,
                String roleTag) {
            this(slotLabel, seatTitle, occupied, isHost, isAi, avatar, null, name, roleTag);
        }
    }

    public record LobbyAnimState(
            boolean viewerIsHost,
            float enterT,
            float closeHover,
            float leaveHover,
            float startHover,
            float[] seatBtnHover,
            float[] seatPopT,
            LobbySeat[] prevSeats,
            float pulseSec) {
        public static LobbyAnimState settled(boolean viewerIsHost) {
            return new LobbyAnimState(
                    viewerIsHost,
                    1f,
                    0f,
                    0f,
                    0f,
                    new float[] {0f, 0f, 0f, 0f},
                    new float[] {1f, 1f, 1f, 1f},
                    new LobbySeat[4],
                    0f);
        }
    }

    public record ResultEntry(
            int rank,
            String name,
            boolean isHost,
            boolean isAi,
            AvatarKind avatar,
            Image skinHead,
            int remainingCards,
            String note) {
        public ResultEntry(
                int rank,
                String name,
                boolean isHost,
                boolean isAi,
                AvatarKind avatar,
                int remainingCards,
                String note) {
            this(rank, name, isHost, isAi, avatar, null, remainingCards, note);
        }
    }

    public record ResultAnimState(
            float enterT,
            float winnerCardT,
            float[] rowEnterT,
            float stripEnterT,
            float closeHover,
            float leaveHover,
            float rematchHover) {
        public static ResultAnimState settled() {
            return new ResultAnimState(1f, 1f, new float[] {1f, 1f, 1f, 1f}, 1f, 0f, 0f, 0f);
        }
    }

    public record ToastCardState(
            int kind,
            int accentArgb,
            String title,
            String detail,
            float slideProgress,
            float alpha,
            float yOffset) {}

    private StarlampOverlayRenderer() {}

    // =========================================================================
    // Single Source of Truth Geometry Helpers (Delegated to StarlampFolioRenderer)
    // =========================================================================

    public static float seatCompassAngleDeg(int slotIndex, int occupiedCount) {
        int k = Math.max(1, Math.min(4, occupiedCount));
        return 90f + slotIndex * (360f / k);
    }

    public static float folioCloseCenterX(float x) {
        return StarlampFolioRenderer.folioCloseCenterX(x);
    }

    public static float folioCloseCenterY(float y) {
        return StarlampFolioRenderer.folioCloseCenterY(y);
    }

    public static Rect lobbyLeaveRect(float x, float y) {
        return StarlampFolioRenderer.lobbyLeaveRect(x, y);
    }

    public static Rect lobbyStartRect(float x, float y) {
        return StarlampFolioRenderer.lobbyStartRect(x, y);
    }

    public static Rect lobbySeatCardRect(float x, float y, int seatIndex) {
        return StarlampFolioRenderer.lobbySeatCardRect(x, y, seatIndex);
    }

    public static Rect lobbyRemoveAiRect(float x, float y, int seatIndex) {
        return StarlampFolioRenderer.lobbyRemoveAiRect(x, y, seatIndex);
    }

    public static Rect lobbyAddAiRect(float x, float y, int seatIndex) {
        return StarlampFolioRenderer.lobbyAddAiRect(x, y, seatIndex);
    }

    public static Rect resultLeaveRect(float x, float y) {
        return StarlampFolioRenderer.resultLeaveRect(x, y);
    }

    public static Rect resultRematchRect(float x, float y) {
        return StarlampFolioRenderer.resultAgainRect(x, y);
    }

    public static float easeOutCubic(float t) {
        float k = clamp01(t);
        float inv = 1f - k;
        return 1f - inv * inv * inv;
    }

    public static float easeOutBack(float t) {
        float k = clamp01(t);
        float c1 = 1.45f;
        float c3 = c1 + 1f;
        float x = k - 1f;
        return 1f + c3 * x * x * x + c1 * x * x;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    // =========================================================================
    // In-Game Minimalist First-Person HUD (ZERO Gameplay Blur / ZERO Dimming!)
    // =========================================================================

    /** Static-preview overload keeping backward compatibility. */
    public static void renderInGameHud(Canvas c, StarlampDraw d, int w, int h, HudState s) {
        renderInGameHud(c, d, null, w, h, s, HudAnimState.settled(s));
    }

    /** Live animated overload without explicit glass instance (falls back cleanly). */
    public static void renderInGameHud(
            Canvas c, StarlampDraw d, int w, int h, HudState s, HudAnimState anim) {
        renderInGameHud(c, d, null, w, h, s, anim);
    }

    /** Static-preview overload with live/offline frosted glass backdrop. */
    public static void renderInGameHud(
            Canvas c, StarlampDraw d, StarlampGlass glass, int w, int h, HudState s) {
        renderInGameHud(c, d, glass, w, h, s, HudAnimState.settled(s));
    }

    /**
     * Renders the live animated first-person 2D HUD directly over an open, 100% bright and
     * unblurred 3D card-table viewport.
     */
    public static void renderInGameHud(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            int w,
            int h,
            HudState s,
            HudAnimState anim) {
        renderInGameHud(c, d, glass, w, h, s, anim, -1);
    }

    public static void renderInGameHud(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            int w,
            int h,
            HudState s,
            HudAnimState anim,
            float opening) {
        if (glass == null) {
            try (StarlampGlass fallback = new StarlampGlass()) {
                renderInGameHudInternal(c, d, fallback, w, h, s, anim, opening);
            }
            return;
        }
        renderInGameHudInternal(c, d, glass, w, h, s, anim, opening);
    }

    private static void renderInGameHudInternal(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            int w,
            int h,
            HudState s,
            HudAnimState anim,
            float opening) {
        HudAnimState a = (anim != null) ? anim : HudAnimState.settled(s);
        float enterAlpha = clamp01(a.hudEnterAlpha());
        float enterSlide = (1f - easeOutCubic(enterAlpha)) * 12f;

        // NOTE: Zero full-screen scrim and zero bottom dark curtain — the 3D card table, felt,
        // cards, and seated players stay 100% bright and crystal clear!

        // Departing cards pass under the compass rim and its first-player nameplate.
        boolean dealUnderlay =
                opening >= 0 && a.renderedHand() != null && !a.renderedHand().isEmpty();
        if (dealUnderlay) drawAnimatedFanHand(c, d, a.renderedHand(), a.flyingCards());
        int hudLayer = StarlampDraw.saveLayerAlpha(c, Rect.makeWH(w, h), enterAlpha);
        c.save();
        c.translate(0f, -enterSlide * 0.6f);

        // 1. Top-left HUB frosted-glass dynamic 2/3/4-seat turn compass
        float compassCx = 94f;
        float compassCy = 94f;
        if (opening >= 0) StarlampDeal.compass(c, d, glass, w, h, s, a, opening);
        else drawTurnCompass(c, d, glass, compassCx, compassCy, s, a);

        // 2. Warm-frosted parchment speech bubbles placed at each speaker's tabletop zone
        drawAnimatedSpeechBubbles(c, d, glass, w, h, a.activeBubbles());
        c.restore();

        // 3. Bottom-left HUB frosted-glass quick-bubble trigger & gliding vertical drawer
        c.save();
        c.translate(0f, enterSlide * 0.5f);
        drawCollapsibleBubbleWidget(c, d, glass, 28f, h - 72f, a);
        c.restore();
        c.restoreToCount(hudLayer);

        if (dealUnderlay) return;
        // 4. Restrained central table play-release halo while dragging a card
        drawPlayZoneBackdrop(c, d, w, h, a, s.activeColor());

        // 5. Bright, even-arc bottom fan hand + dragged card + flying played cards
        if (a.renderedHand() != null && !a.renderedHand().isEmpty()) {
            drawAnimatedFanHand(c, d, a.renderedHand(), a.flyingCards());
        } else {
            drawStaticFanHand(c, d, w, h, s);
            drawFlyingCards(c, d, a.flyingCards());
        }

        // 6. Frosted floating release/reject pill above dragged card
        drawPlayZoneLabel(c, d, glass, w, h, a);
    }

    private static void drawAnimatedSpeechBubbles(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            int w,
            int h,
            List<BubbleVisual> bubbles) {
        if (bubbles == null || bubbles.isEmpty()) return;
        for (BubbleVisual b : bubbles) {
            if (b.alpha() <= 0.01f || b.text() == null || b.text().isEmpty()) continue;
            float tw = d.measureText(b.text(), 12.5f, true, false);
            float bw = tw + 28f;
            float bh = 32f;
            float bx;
            float by;
            float tailAnchorX;
            switch (b.relativeOffset()) {
                case 0 -> { // Self: right side above hand
                    bx = w * 0.625f;
                    by = h * 0.61f + b.slideY();
                    tailAnchorX = bx + Math.min(22f, bw * 0.28f);
                }
                case 1 -> { // Left opponent
                    bx = w * 0.255f - bw * 0.5f;
                    by = h * 0.355f + b.slideY();
                    tailAnchorX = bx + bw * 0.5f;
                }
                case 2 -> { // Top-Center opponent
                    bx = w * 0.50f - bw * 0.5f;
                    by = h * 0.160f + b.slideY();
                    tailAnchorX = bx + bw * 0.5f;
                }
                default -> { // Right opponent (3)
                    bx = w * 0.745f - bw * 0.5f;
                    by = h * 0.355f + b.slideY();
                    tailAnchorX = bx + bw * 0.5f;
                }
            }
            int save =
                    StarlampDraw.saveLayerAlpha(
                            c, Rect.makeXYWH(bx - 22f, by - 18f, bw + 44f, bh + 44f), b.alpha());
            drawSpeechBubbleInternal(c, d, glass, bx, by, bw, bh, b.text(), tailAnchorX);
            c.restoreToCount(save);
        }
    }

    private static void drawPlayZoneBackdrop(
            Canvas c, StarlampDraw d, int w, int h, HudAnimState a, CardColor activeColor) {
        if (a.playZoneGlow() <= 0.01f) return;
        float cx = w * 0.5f;
        float cy = h * 0.48f;
        float g = easeOutCubic(a.playZoneGlow());
        int suitCol =
                (activeColor == null || activeColor == CardColor.WILD)
                        ? StarlampDraw.ACCENT_GOLD
                        : activeColor.light;
        int glowCol = StarlampDraw.lerpColor(StarlampDraw.ACCENT_GOLD, suitCol, 0.32f);

        // Restrained luminous table halo + crisp solid hairline oval (no harsh dashed clutter)
        d.drawGlowCircle(
                c, cx, cy, 144f + 16f * g, StarlampDraw.withAlpha(glowCol, 0.18f * g), 0x00000000);
        float rx = 112f + 8f * g;
        float ry = 54f + 4f * g;
        c.drawOval(
                Rect.makeXYWH(cx - rx - 5f, cy - ry - 3f, (rx + 5f) * 2f, (ry + 3f) * 2f),
                d.stroke(StarlampDraw.withAlpha(StarlampDraw.ACCENT_ICE, 0.24f * g), 0.9f));
        c.drawOval(
                Rect.makeXYWH(cx - rx, cy - ry, rx * 2f, ry * 2f),
                d.stroke(
                        StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD_ACTIVE, 0.58f * g), 1.35f));
    }

    private static void drawPlayZoneLabel(
            Canvas c, StarlampDraw d, StarlampGlass glass, int w, int h, HudAnimState a) {
        float anchorX = w * 0.5f;
        float anchorY = h * 0.34f;
        if (a.renderedHand() != null) {
            for (RenderedHandCard rc : a.renderedHand()) {
                if (rc.dragging()) {
                    anchorX = rc.cx();
                    anchorY = Math.max(76f, rc.cy() - 104f);
                    break;
                }
            }
        }
        if (a.playZoneGlow() > 0.01f) {
            float g = easeOutCubic(a.playZoneGlow());
            String txt = "松手出牌";
            float tw = d.measureText(txt, 12.5f, true, false);
            float pw = tw + 44f;
            float ph = 32f;
            float px = anchorX - pw * 0.5f;
            float py = anchorY - ph * 0.5f + (1f - g) * 6f;
            int save =
                    StarlampDraw.saveLayerAlpha(
                            c, Rect.makeXYWH(px - 24f, py - 18f, pw + 48f, ph + 44f), g);
            glass.drawFrostedSurface(
                    c,
                    px,
                    py,
                    pw,
                    ph,
                    StarlampDraw.pillRadius(ph),
                    GlassPreset.HUD_PILL,
                    0.35f,
                    0f,
                    StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD_ACTIVE, 0.72f));
            d.drawIconStarlamp(
                    c, px + 17f, py + ph * 0.5f, 5.2f, StarlampDraw.ACCENT_GOLD_ACTIVE, 0xFFFFF8E6);
            d.drawTextLeft(
                    c,
                    txt,
                    px + 28f,
                    py + ph * 0.5f + 4.5f,
                    12.5f,
                    true,
                    StarlampDraw.ACCENT_GOLD_ACTIVE);
            c.restoreToCount(save);
        }

        if (a.rejectHintAlpha() > 0.01f
                && a.rejectHintText() != null
                && !a.rejectHintText().isEmpty()) {
            float ra = clamp01(a.rejectHintAlpha());
            float tw = d.measureText(a.rejectHintText(), 12f, true, false);
            float pw = tw + 34f;
            float ph = 30f;
            float px = anchorX - pw * 0.5f;
            float py = anchorY - ph * 0.5f;
            int save =
                    StarlampDraw.saveLayerAlpha(
                            c, Rect.makeXYWH(px - 24f, py - 18f, pw + 48f, ph + 44f), ra);
            glass.drawFrostedSurface(
                    c,
                    px,
                    py,
                    pw,
                    ph,
                    StarlampDraw.pillRadius(ph),
                    GlassPreset.HUD_PILL,
                    0f,
                    0f,
                    StarlampDraw.withAlpha(StarlampDraw.ACCENT_CORAL, 0.68f));
            d.drawTextCentered(
                    c, a.rejectHintText(), anchorX, py + ph * 0.5f, 12f, true, false, 0xFFF4D0CC);
            c.restoreToCount(save);
        }
    }

    /**
     * Dynamic top-left HUB frosted-glass circular turn-order compass:
     *
     * <ul>
     *   <li>Strictly lays out ONLY actually seated players (2, 3, or 4) — zero ghost empty seats!
     *   <li>Index 0 is always the local player at bottom (90 deg).
     *   <li>Refined frosted-glass dial with delicate concentric brass/ice rings, smooth champagne
     *       active-turn halo, animated directional arcs, and crisp pixel avatars.
     * </ul>
     */
    static void drawTurnCompass(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float cx,
            float cy,
            HudState s,
            HudAnimState anim) {
        float ringR = 54f;
        float bgR = 76f;
        int k = Math.max(1, Math.min(4, s.seats().size()));
        int suitCol = anim.blendedSuitColor();

        // HUB frosted-glass circular dial base with subtle outer frost rim
        glass.drawFrostedCircle(c, cx, cy, bgR, GlassPreset.HUD_DRAWER);

        // Delicate concentric suit tint halo & artisan hairline rings
        c.drawCircle(cx, cy, bgR - 1.5f, d.stroke(StarlampDraw.withAlpha(suitCol, 0.42f), 1.35f));
        c.drawCircle(cx, cy, bgR - 5.5f, d.stroke(0x1AE4C98E, 0.85f));
        c.drawCircle(cx, cy, ringR, d.stroke(0x1EC4D7E8, 0.9f));

        // Dynamic k curved directional arrows between the k seated players
        if (k >= 2) {
            Rect arcBox = Rect.makeXYWH(cx - ringR, cy - ringR, ringR * 2f, ringR * 2f);
            float stepDeg = 360f / k;
            float marginDeg = (k == 2) ? 31f : (k == 3 ? 28f : 27f);
            float fullSweep = Math.max(18f, stepDeg - marginDeg * 2f);

            float dirMag = Math.abs(anim.dirBlend());
            float dirSign = (anim.dirBlend() >= 0f) ? 1f : -1f;
            float arcAlpha = 0.28f + 0.72f * dirMag;
            float visibleSweep = fullSweep * (0.45f + 0.55f * dirMag);
            float shrinkPad = (fullSweep - visibleSweep) * 0.5f;

            for (int i = 0; i < k; i++) {
                float baseAng = seatCompassAngleDeg(i, k);
                float start = baseAng + marginDeg + shrinkPad;
                c.drawArc(
                        arcBox.getLeft(),
                        arcBox.getTop(),
                        arcBox.getRight(),
                        arcBox.getBottom(),
                        start,
                        visibleSweep,
                        false,
                        d.stroke(
                                StarlampDraw.withAlpha(StarlampDraw.ACCENT_ICE, 0.68f * arcAlpha),
                                1.75f));
                if (dirMag > 0.12f) {
                    float tipAngleDeg = (dirSign > 0f) ? (start + visibleSweep) : start;
                    drawCompassArrowHead(
                            c,
                            d,
                            cx,
                            cy,
                            ringR,
                            tipAngleDeg,
                            dirSign,
                            StarlampDraw.withAlpha(0xFFE4F4FC, 0.90f * dirMag));
                }
            }
        }

        // Gliding champagne-gold orbital highlight along the compass ring (no harsh neon clutter)
        if (anim.hasCompassRingAngle()) {
            double rad = Math.toRadians(anim.compassRingAngleDeg());
            float gx = cx + (float) Math.cos(rad) * ringR;
            float gy = cy + (float) Math.sin(rad) * ringR;
            Rect ringBox = Rect.makeXYWH(cx - ringR, cy - ringR, ringR * 2f, ringR * 2f);
            c.drawArc(
                    ringBox.getLeft(),
                    ringBox.getTop(),
                    ringBox.getRight(),
                    ringBox.getBottom(),
                    anim.compassRingAngleDeg() - 18f,
                    36f,
                    false,
                    d.stroke(StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD_ACTIVE, 0.56f), 2.5f));
            d.drawGlowCircle(
                    c,
                    gx,
                    gy,
                    27f,
                    StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD_ACTIVE, 0.30f),
                    0x00F3D78C);
        }

        // Center hub medallion: active color jewel + elastic +N or StarTide emblem
        float badgeScale = Math.max(0.7f, anim.centerBadgeScale());
        c.save();
        c.translate(cx, cy);
        c.scale(badgeScale, badgeScale);
        glass.drawFrostedCircle(
                c,
                0f,
                0f,
                21.5f,
                GlassPreset.SUB_CARD,
                0f,
                0f,
                StarlampDraw.withAlpha(suitCol, 0.72f));
        if (s.pendingDrawStack() > 0) {
            c.drawCircle(0f, 0f, 17f, d.fill(StarlampDraw.ACCENT_CORAL_ALERT));
            c.drawCircle(0f, 0f, 17f, d.stroke(0x66FFF4E0, 1.0f));
            d.drawInkCentered(c, "+" + s.pendingDrawStack(), 0f, 0f, 13.5f, true, true, 0xFFFFFFFF);
        } else if (s.starTideActive()) {
            d.drawIconStarlamp(c, 0f, 0f, 12.5f, StarlampDraw.ACCENT_ICE, 0xFFFFF8E6);
        } else {
            d.drawGlowCircle(c, 0f, 0f, 15.5f, StarlampDraw.withAlpha(suitCol, 0.28f), 0x00000000);
            c.drawCircle(0f, 0f, 9.5f, d.fill(suitCol));
            c.drawCircle(0f, 0f, 9.5f, d.stroke(0xCCFFFFFF, 1.15f));
        }
        c.restore();

        // Seated player avatars around the compass (strictly k seated players, zero ghosts!)
        for (int i = 0; i < k; i++) {
            CompassSeat seat = s.seats().get(i);
            double rad = Math.toRadians(seatCompassAngleDeg(i, k));
            float ax = cx + (float) Math.cos(rad) * ringR;
            float ay = cy + (float) Math.sin(rad) * ringR;
            float actT =
                    (anim.seatActiveT() != null && i < anim.seatActiveT().length)
                            ? clamp01(anim.seatActiveT()[i])
                            : (seat.activeTurn() ? 1f : 0f);
            float ar = 16.5f + 2.4f * actT;

            // Subtle dark halo behind avatar circle so pixels pop over frosted backdrop
            c.drawCircle(ax, ay, ar + 1.2f, d.fill(0xAA101B28));
            drawPixelAvatarCircle(c, d, ax, ay, ar, seat.avatar(), seat.skinHead());
            int strokeCol =
                    StarlampDraw.lerpColor(0x78A8C0D6, StarlampDraw.ACCENT_GOLD_ACTIVE, actT);
            c.drawCircle(ax, ay, ar, d.stroke(strokeCol, 1.25f + 1.55f * actT));

            // Refined card-count badge on lower-right of each avatar
            float bx = ax + ar * 0.72f;
            float by = ay + ar * 0.68f;
            boolean danger = seat.cardCount() == 1;
            int pipFill = danger ? StarlampDraw.ACCENT_CORAL_ALERT : 0xE8162332;
            int pipStroke = danger ? StarlampDraw.ACCENT_GOLD_ACTIVE : 0x68C4D7E8;
            c.drawCircle(bx, by, 8.6f, d.fill(pipFill));
            c.drawCircle(bx, by, 8.6f, d.stroke(pipStroke, 1.0f));
            d.drawInkCentered(
                    c,
                    Integer.toString(seat.cardCount()),
                    bx,
                    by,
                    9.5f,
                    true,
                    false,
                    StarlampDraw.INK_PRIMARY);
        }
    }

    private static void drawCompassArrowHead(
            Canvas c,
            StarlampDraw d,
            float cx,
            float cy,
            float r,
            float angleDeg,
            float dirSign,
            int color) {
        double rad = Math.toRadians(angleDeg);
        float px = cx + (float) Math.cos(rad) * r;
        float py = cy + (float) Math.sin(rad) * r;
        float tx = -(float) Math.sin(rad) * dirSign;
        float ty = (float) Math.cos(rad) * dirSign;
        float nx = (float) Math.cos(rad);
        float ny = (float) Math.sin(rad);

        // Sleek anti-aliased chevron tip matching HUB direction-arc craft
        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(px - tx * 4.4f + nx * 3.4f, py - ty * 4.4f + ny * 3.4f);
            pb.lineTo(px + tx * 2.2f, py + ty * 2.2f);
            pb.lineTo(px - tx * 4.4f - nx * 3.4f, py - ty * 4.4f - ny * 3.4f);
            try (Path path = pb.build()) {
                c.drawPath(path, d.stroke(color, 1.75f));
            }
        }
    }

    static void drawPixelAvatarCircle(
            Canvas c,
            StarlampDraw d,
            float cx,
            float cy,
            float r,
            AvatarKind kind,
            Image skinHead) {
        c.save();
        try (PathBuilder pb = new PathBuilder()) {
            pb.addCircle(cx, cy, r);
            try (Path clip = pb.build()) {
                c.clipPath(clip, ClipMode.INTERSECT, true);
            }
        }
        float left = cx - r;
        float top = cy - r;
        float size = r * 2f;
        // Resource reloads may retire a skin while the previous seat is still fading.
        if (skinHead != null && !skinHead.isClosed()) {
            c.drawImageRect(
                    skinHead,
                    Rect.makeWH(skinHead.getWidth(), skinHead.getHeight()),
                    Rect.makeXYWH(left, top, size, size),
                    SamplingMode.DEFAULT,
                    null,
                    false);
        } else {
            drawPixelAvatarGrid(c, d, left, top, size / 8f, kind);
        }
        c.restore();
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
                Rect.makeXYWH(
                        left + gx * cell, top + gy * cell, gw * cell + 0.4f, gh * cell + 0.4f),
                d.fill(color));
    }

    /**
     * Bottom-left HUB frosted-glass quick-bubble trigger button & collapsible vertical drawer with
     * smooth gliding highlight row.
     */
    private static void drawCollapsibleBubbleWidget(
            Canvas c, StarlampDraw d, StarlampGlass glass, float x, float y, HudAnimState anim) {
        float sz = 42f;
        float openT = clamp01(anim.bubbleMenuOpenT());
        float hov = clamp01(anim.bubbleBtnHover());
        float btnScale = 1.0f + 0.045f * hov;
        float bCx = x + sz * 0.5f;
        float bCy = y + sz * 0.5f;

        // 1. HUB frosted-glass rounded square toggle button (R = R_TRIGGER_SQ = 11f)
        c.save();
        c.translate(bCx, bCy - 1.2f * hov);
        c.scale(btnScale, btnScale);
        c.translate(-bCx, -bCy);

        float activeMix = Math.max(openT, hov);
        int borderOverride =
                (activeMix > 0.02f)
                        ? StarlampDraw.lerpColor(
                                0x3EC4D7E8,
                                StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD, 0.76f),
                                activeMix)
                        : 0;
        glass.drawFrostedSurface(
                c,
                x,
                y,
                sz,
                sz,
                StarlampDraw.R_TRIGGER_SQ,
                GlassPreset.HUD_DRAWER,
                hov,
                openT * 0.35f,
                borderOverride);

        int iconCol =
                StarlampDraw.lerpColor(
                        StarlampDraw.INK_PRIMARY, StarlampDraw.ACCENT_GOLD, activeMix);
        d.drawIconChatBubble(c, bCx, bCy, 18.5f, iconCol, 1.55f);
        c.restore();

        if (openT <= 0.01f) return;

        // 2. Smoothly sliding & fading vertical HUB frosted-glass drawer (R = R_DRAWER = 14f)
        String[] phrases = QUICK_BUBBLES;
        float pw = 164f;
        float rowH = 34f;
        float headerH = 32f;
        float ph = headerH + phrases.length * rowH + 8f;
        float px = x;
        float py = y - ph - 10f;

        float eased = easeOutCubic(openT);
        float slideY = (1f - eased) * 14f;
        float menuScale = 0.95f + 0.05f * eased;

        int menuLayer =
                StarlampDraw.saveLayerAlpha(
                        c, Rect.makeXYWH(px - 28f, py - 24f, pw + 56f, ph + 64f), eased);
        c.save();
        c.translate(px, py + ph + slideY);
        c.scale(menuScale, menuScale);
        c.translate(-px, -(py + ph));

        glass.drawFrostedSurface(c, px, py, pw, ph, StarlampDraw.R_DRAWER, GlassPreset.HUD_DRAWER);

        // Clean HUB header
        d.drawIconStarlamp(c, px + 18f, py + 16.5f, 4.8f, StarlampDraw.ACCENT_GOLD, 0xFFFFF8E6);
        d.drawTextLeft(c, "快捷气泡", px + 29f, py + 21f, 11.5f, true, StarlampDraw.ACCENT_GOLD);
        d.drawDividerH(c, px + 12f, px + pw - 12f, py + headerH, StarlampDraw.HAIRLINE_DIVIDER);

        // Gliding champagne-gold hover row highlight (smooth rounded pill + clipped left accent)
        float glideAlpha = clamp01(anim.bubbleGlideAlpha());
        if (glideAlpha > 0.01f) {
            float gy = py + headerH + 4f + anim.bubbleGlideRow() * rowH;
            float rx = px + 6f;
            float ry = gy + 1.5f;
            float rw = pw - 12f;
            float rh = rowH - 3f;
            float rr = 8f;
            d.fillLinearRRect(
                    c,
                    rx,
                    ry,
                    rw,
                    rh,
                    rr,
                    rx,
                    ry,
                    rx + rw,
                    ry,
                    new int[] {
                        StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD, 0.22f * glideAlpha),
                        StarlampDraw.withAlpha(StarlampDraw.ACCENT_ICE, 0.05f * glideAlpha)
                    },
                    new float[] {0f, 1f});
            d.drawLeftAccentSpine(
                    c,
                    rx,
                    ry,
                    rw,
                    rh,
                    rr,
                    2.5f,
                    StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD_ACTIVE, 0.92f * glideAlpha));
        }

        for (int i = 0; i < phrases.length; i++) {
            float ry = py + headerH + 4f + i * rowH;
            float dist = Math.abs(anim.bubbleGlideRow() - i);
            float rowFocus = glideAlpha * Math.max(0f, 1f - dist);
            if (i > 0) {
                float sepFade = 1f - Math.min(1f, rowFocus * 1.4f);
                if (sepFade > 0.05f) {
                    d.drawDividerH(
                            c,
                            px + 14f,
                            px + pw - 14f,
                            ry,
                            StarlampDraw.withAlpha(0xFFC4D7E8, 0.10f * sepFade));
                }
            }
            int dotCol =
                    StarlampDraw.lerpColor(
                            StarlampDraw.withAlpha(StarlampDraw.ACCENT_ICE, 0.65f),
                            StarlampDraw.ACCENT_GOLD_ACTIVE,
                            rowFocus);
            int txtCol =
                    StarlampDraw.lerpColor(
                            StarlampDraw.INK_SECONDARY, StarlampDraw.INK_PRIMARY, rowFocus);
            c.drawCircle(px + 19f, ry + rowH * 0.5f, 2.0f + 0.9f * rowFocus, d.fill(dotCol));
            d.drawTextLeft(
                    c,
                    phrases[i],
                    px + 29f + 2.0f * rowFocus,
                    ry + rowH * 0.5f + 4.5f,
                    12.5f,
                    rowFocus > 0.45f,
                    txtCol);
        }

        c.restore();
        c.restoreToCount(menuLayer);
    }

    /** Warm-frosted parchment speech bubble with soft shadow and clean pointer tail. */
    public static void drawSpeechBubble(
            Canvas c, StarlampDraw d, float anchorX, float y, String text, boolean alignLeft) {
        try (StarlampGlass fallback = new StarlampGlass()) {
            drawSpeechBubble(c, d, fallback, anchorX, y, text, alignLeft);
        }
    }

    /** Warm-frosted parchment speech bubble with live frosted-glass backdrop. */
    public static void drawSpeechBubble(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float anchorX,
            float y,
            String text,
            boolean alignLeft) {
        float tw = d.measureText(text, 12.5f, true, false);
        float bw = tw + 28f;
        float bh = 32f;
        float bx = alignLeft ? anchorX : (anchorX - bw);
        float tailX =
                alignLeft
                        ? (bx + Math.min(22f, bw * 0.30f))
                        : (bx + bw - Math.min(22f, bw * 0.30f));
        drawSpeechBubbleInternal(c, d, glass, bx, y, bw, bh, text, tailX);
    }

    private static void drawSpeechBubbleInternal(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float bx,
            float by,
            float bw,
            float bh,
            String text,
            float tailAnchorX) {
        glass.drawSpeechBubble(c, bx, by, bw, bh, StarlampDraw.R_SPEECH, tailAnchorX, true);
        d.drawTextCentered(
                c,
                text,
                bx + bw * 0.5f,
                by + bh * 0.5f,
                12.5f,
                true,
                false,
                StarlampDraw.INK_ON_PARCHMENT);
    }

    /** Renders live spring-animated hand cards (bright, even arc, drag-to-play tactile lift). */
    public static void drawAnimatedFanHand(
            Canvas c,
            StarlampDraw d,
            List<RenderedHandCard> cards,
            List<FlyingCardVisual> flyingCards) {
        float cardW = 104f;
        float cardH = 148f;

        // Pass 0: non-hovered, non-dragging cards
        for (RenderedHandCard rc : cards) {
            if (rc.dragging() || rc.hoverGlow() > 0.35f) continue;
            drawSingleRenderedHandCard(c, d, rc, cardW, cardH);
        }
        // Pass 1: hovered non-dragging cards on top
        for (RenderedHandCard rc : cards) {
            if (rc.dragging() || rc.hoverGlow() <= 0.35f) continue;
            drawSingleRenderedHandCard(c, d, rc, cardW, cardH);
        }
        // Pass 2: flying cards soaring to table center
        drawFlyingCards(c, d, flyingCards);
        // Pass 3: currently dragged card strictly topmost
        for (RenderedHandCard rc : cards) {
            if (!rc.dragging()) continue;
            drawSingleRenderedHandCard(c, d, rc, cardW, cardH);
        }
    }

    private static void drawSingleRenderedHandCard(
            Canvas c, StarlampDraw d, RenderedHandCard rc, float cardW, float cardH) {
        if (rc.alpha() <= 0.01f) return;
        float sc = Math.max(0.2f, rc.scale());
        Rect layerBounds =
                Rect.makeXYWH(
                        rc.cx() - cardW * sc * 0.9f - 28f,
                        rc.cy() - cardH * sc * 0.9f - 28f,
                        cardW * sc * 1.8f + 56f,
                        cardH * sc * 1.8f + 56f);
        int alphaLayer = StarlampDraw.saveLayerAlpha(c, layerBounds, rc.alpha());
        c.save();
        c.translate(rc.cx(), rc.cy());
        c.rotate(rc.angleDeg());
        c.scale(sc * Math.max(.036f, Math.abs(rc.flip())), sc);
        if (rc.flip() < 0) {
            StarlampCardArt.drawCardBack(c, d, -cardW * .5f, -cardH * .5f, cardW, cardH);
            c.restore();
            c.restoreToCount(alphaLayer);
            return;
        }

        // Restrained champagne-gold play-ready aura when dragged past threshold
        if (rc.playReady() > 0.02f) {
            float pr = clamp01(rc.playReady());
            d.fillShadowRRect(
                    c,
                    -cardW * 0.5f - 3f,
                    -cardH * 0.5f - 3f,
                    cardW + 6f,
                    cardH + 6f,
                    8f,
                    0f,
                    0f,
                    15f,
                    StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD_ACTIVE, 0.55f * pr));
        }

        // Always pass playable = true so hand cards remain uniformly bright and crisp
        boolean highlight = rc.dragging() || rc.hoverGlow() > 0.35f;
        d.handImages.draw(c, d, rc.card(), highlight);

        if (rc.playable() > .01f && !rc.dragging()) {
            StarlampMotionArt.cardTip(c, d, rc.playable(), rc.wave());
        }

        if (rc.playReady() > 0.02f) {
            d.strokeRRect(
                    c,
                    -cardW * 0.5f - 1.5f,
                    -cardH * 0.5f - 1.5f,
                    cardW + 3f,
                    cardH + 3f,
                    6.5f,
                    StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD_ACTIVE, 0.90f * rc.playReady()),
                    2.2f);
        }

        c.restore();
        c.restoreToCount(alphaLayer);
    }

    private static void drawFlyingCards(
            Canvas c, StarlampDraw d, List<FlyingCardVisual> flyingCards) {
        if (flyingCards == null || flyingCards.isEmpty()) return;
        float cardW = 104f;
        float cardH = 148f;
        for (FlyingCardVisual fc : flyingCards) {
            if (fc.alpha() <= 0.01f) continue;
            float sc = Math.max(0.2f, fc.scale());
            Rect bounds =
                    Rect.makeXYWH(
                            fc.cx() - cardW * sc - 24f,
                            fc.cy() - cardH * sc - 24f,
                            cardW * sc * 2f + 48f,
                            cardH * sc * 2f + 48f);
            int layer = StarlampDraw.saveLayerAlpha(c, bounds, fc.alpha());
            c.save();
            c.translate(fc.cx(), fc.cy());
            c.rotate(fc.angleDeg());
            float tilt = StarlampMotionArt.smooth(fc.progress(), .12f, 1);
            c.scale(sc, sc * (1 - .45f * tilt));
            d.drawGlowCircle(
                    c,
                    0f,
                    0f,
                    70f,
                    StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD, 0.25f * (1f - fc.progress())),
                    0x00000000);
            d.handImages.draw(c, d, fc.card(), true);
            c.restore();
            c.restoreToCount(layer);
        }
    }

    /** Static-preview bottom arc fan hand: bright, even arc, neighbor spread on hover. */
    private static void drawStaticFanHand(Canvas c, StarlampDraw d, int w, int h, HudState s) {
        List<StarlampCard> hand = s.hand();
        int n = hand.size();
        if (n == 0) return;

        float cardW = 104f;
        float cardH = 148f;
        float spacing = Math.min(76f, (w * 0.54f) / Math.max(1, n));
        float totalW = (n - 1) * spacing;
        float startX = w * 0.5f - totalW * 0.5f;
        float baseY = h - cardH - 36f;

        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < n; i++) {
                boolean hovered = (i == s.hoveredIndex());
                if ((pass == 0 && hovered) || (pass == 1 && !hovered)) continue;
                float norm = (n == 1) ? 0f : ((i / (float) (n - 1)) * 2f - 1f);
                float angle = norm * 9.5f;
                float arcDrop = norm * norm * 18f;
                float lift = hovered ? -28f : 0f;
                float spread = 0f;
                if (s.hoveredIndex() >= 0 && !hovered) {
                    int diff = i - s.hoveredIndex();
                    float mag = Math.max(0f, 24f - (Math.abs(diff) - 1) * 8f);
                    spread = diff < 0 ? -mag : mag;
                }

                float cx = startX + i * spacing + spread;
                float cy = baseY + arcDrop + lift + cardH * 0.5f;
                float sc = hovered ? 1.12f : 1.0f;

                c.save();
                c.translate(cx, cy);
                c.rotate(hovered ? angle * 0.2f : angle);
                c.scale(sc, sc);
                StarlampCardArt.drawCard(
                        c,
                        d,
                        hand.get(i),
                        -cardW * 0.5f,
                        -cardH * 0.5f,
                        cardW,
                        cardH,
                        true,
                        hovered);
                c.restore();
            }
        }
    }

    // =========================================================================
    // 3 Black-Card Floating Dials (Vivid Sectors + HUB Artisan Brass & Frosted Glass)
    // =========================================================================

    /** Modal 1 (Static preview overload). */
    public static void renderColorPickerCard(Canvas c, StarlampDraw d, float cx, float cy) {
        renderColorPickerCard(c, d, null, cx, cy, 1f, new float[] {0f, 1f, 0f, 0f}, -1, 0f);
    }

    /** Modal 1 (Static preview overload with glass). */
    public static void renderColorPickerCard(
            Canvas c, StarlampDraw d, StarlampGlass glass, float cx, float cy) {
        renderColorPickerCard(c, d, glass, cx, cy, 1f, new float[] {0f, 1f, 0f, 0f}, -1, 0f);
    }

    /** Modal 1 (Backward-compatible live overload). */
    public static void renderColorPickerCard(
            Canvas c, StarlampDraw d, float cx, float cy, int hovered, float pickFlash) {
        float[] hoverT = new float[4];
        if (hovered >= 0 && hovered < 4) hoverT[hovered] = 1f;
        renderColorPickerCard(
                c, d, null, cx, cy, 1f, hoverT, pickFlash > 0f ? hovered : -1, pickFlash);
    }

    /** Modal 1 (Full Animated, without explicit glass). */
    public static void renderColorPickerCard(
            Canvas c,
            StarlampDraw d,
            float cx,
            float cy,
            float openT,
            float[] sectorHoverT,
            int flashSector,
            float pickFlash) {
        renderColorPickerCard(c, d, null, cx, cy, openT, sectorHoverT, flashSector, pickFlash);
    }

    /** Modal 1 (Full Animated): 焕色四色琉璃罗盘 — HUB frosted bezel, elastic open, sector pop. */
    public static void renderColorPickerCard(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float cx,
            float cy,
            float openT,
            float[] sectorHoverT,
            int flashSector,
            float pickFlash) {
        renderColorPickerCard(
                c, d, glass, cx, cy, openT, sectorHoverT, flashSector, pickFlash, null);
    }

    public static void renderColorPickerCard(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float cx,
            float cy,
            float openT,
            float[] sectorHoverT,
            int flashSector,
            float pickFlash,
            String[] counts) {
        if (glass == null) {
            try (StarlampGlass fallback = new StarlampGlass()) {
                renderColorPickerCardInternal(
                        c,
                        d,
                        fallback,
                        cx,
                        cy,
                        openT,
                        sectorHoverT,
                        flashSector,
                        pickFlash,
                        counts);
            }
            return;
        }
        renderColorPickerCardInternal(
                c, d, glass, cx, cy, openT, sectorHoverT, flashSector, pickFlash, counts);
    }

    private static void renderColorPickerCardInternal(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float cx,
            float cy,
            float openT,
            float[] sectorHoverT,
            int flashSector,
            float pickFlash,
            String[] counts) {
        float open = clamp01(openT);
        if (open <= 0.01f && pickFlash <= 0.01f) return;

        float r = 114f;
        float popScale = StarlampDial.colorScale(open);
        float alpha = Math.max(clamp01(open * 1.25f), clamp01(pickFlash));
        int layer =
                StarlampDraw.saveLayerAlpha(
                        c,
                        Rect.makeXYWH(cx - r - 96f, cy - r - 96f, (r + 96f) * 2f, (r + 96f) * 2f),
                        alpha);
        if (open > 0.02f && open < 0.92f) {
            float ringAlpha = (1f - open) * 0.58f;
            c.drawCircle(
                    cx,
                    cy,
                    r + 10f + open * 34f,
                    d.stroke(StarlampDraw.withAlpha(StarlampDraw.ACCENT_ICE, ringAlpha), 1.6f));
        }
        c.save();
        c.translate(cx, cy);
        c.scale(popScale, popScale);
        c.translate(-cx, -cy);

        float[] startAngles = {-90f, 0f, 90f, 180f};

        if (pickFlash > 0.01f && flashSector >= 0 && flashSector < 4) {
            float expand = 1f - pickFlash;
            int flashCol = StarlampDial.suit(flashSector).primary;
            d.drawGlowCircle(
                    c,
                    cx,
                    cy,
                    r + 74f * expand,
                    StarlampDraw.withAlpha(flashCol, 0.45f * pickFlash),
                    0x00000000);
            c.drawCircle(
                    cx,
                    cy,
                    r + 16f + 52f * expand,
                    d.stroke(
                            StarlampDraw.withAlpha(
                                    StarlampDraw.ACCENT_GOLD_ACTIVE, 0.80f * pickFlash),
                            2.0f * pickFlash));
            for (int k = 0; k < 8; k++) {
                double ang = Math.toRadians(k * 45.0 + expand * 18.0);
                float dist = r + 20f + 50f * expand;
                d.drawStarSparkle(
                        c,
                        cx + (float) Math.cos(ang) * dist,
                        cy + (float) Math.sin(ang) * dist,
                        6.0f * pickFlash,
                        2.0f * pickFlash,
                        StarlampDraw.withAlpha(0xFFFFF8DC, pickFlash));
            }
        }

        // HUB frosted-glass outer bezel with champagne-gold hairline trim
        glass.drawFrostedCircle(
                c,
                cx,
                cy,
                r + 15f,
                GlassPreset.HUD_DRAWER,
                0f,
                0f,
                StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD, 0.56f));
        c.drawCircle(cx, cy, r + 9.5f, d.stroke(0x2CDCEBFF, 0.9f));

        // 4 vivid suit sectors with smooth pop-out
        for (int i = 0; i < 4; i++) {
            float ht =
                    (sectorHoverT != null && i < sectorHoverT.length)
                            ? clamp01(sectorHoverT[i])
                            : 0f;
            float burst = (i == flashSector) ? pickFlash : 0f;
            float rad = r + 8.5f * easeOutBack(ht) + 5.5f * burst;
            float midAng = (float) Math.toRadians(startAngles[i] + 45f);
            float outDist = 2.5f + 6.0f * easeOutBack(ht) + 5.5f * burst;
            float ox = (float) Math.cos(midAng) * outDist;
            float oy = (float) Math.sin(midAng) * outDist;
            Rect arcBox = Rect.makeXYWH(cx + ox - rad, cy + oy - rad, rad * 2f, rad * 2f);
            if (ht > 0.02f || burst > 0.02f) {
                float glowA = Math.max(ht, burst);
                d.drawGlowCircle(
                        c,
                        cx + ox,
                        cy + oy,
                        rad + 16f,
                        StarlampDraw.withAlpha(StarlampDial.suit(i).light, 0.24f * glowA),
                        0x00000000);
            }
            c.drawArc(
                    arcBox.getLeft(),
                    arcBox.getTop(),
                    arcBox.getRight(),
                    arcBox.getBottom(),
                    startAngles[i] + 2.5f,
                    85f,
                    true,
                    d.fill(StarlampDial.suit(i).primary));
            int borderCol =
                    StarlampDraw.lerpColor(
                            StarlampDraw.ACCENT_GOLD, 0xFFFFFFFF, Math.max(ht, burst));
            c.drawArc(
                    arcBox.getLeft(),
                    arcBox.getTop(),
                    arcBox.getRight(),
                    arcBox.getBottom(),
                    startAngles[i] + 2.5f,
                    85f,
                    true,
                    d.stroke(borderCol, 1.35f + 1.35f * Math.max(ht, burst)));

            float sx = cx + ox + (float) Math.cos(midAng) * rad * .61f;
            float sy = cy + oy + (float) Math.sin(midAng) * rad * .61f;
            int inner = StarlampDraw.lerpColor(StarlampDial.suit(i).deep, 0xFF101D35, .34f);
            c.drawArc(
                    cx + ox - rad + 4,
                    cy + oy - rad + 4,
                    cx + ox + rad - 4,
                    cy + oy + rad - 4,
                    startAngles[i] + 6,
                    78,
                    false,
                    d.stroke(0x60FFF6E2, 1.15f));
            if (counts != null && counts[i] != null) {
                d.fillRRect(c, sx - 24, sy - 15, 48, 19, 5, StarlampDraw.withAlpha(inner, .82f));
                d.drawTextCentered(
                        c, StarlampDial.suit(i).zhName, sx, sy - 5.5f, 13, true, false, 0xFFFFFAE4);
                d.drawTextCentered(c, counts[i], sx + .45f, sy + 12.8f, 12, true, false, inner);
                d.drawTextCentered(c, counts[i], sx, sy + 12, 12, true, false, 0xFFFFFFFF);
                StarlampMotionArt.star(
                        c,
                        d,
                        cx + ox + (float) Math.cos(midAng) * rad * .865f,
                        cy + oy + (float) Math.sin(midAng) * rad * .865f,
                        3.3f + ht * 2,
                        .89f,
                        0xFFFFF3B8);
            } else {
                d.drawStarSparkle(
                        c,
                        sx,
                        sy,
                        6.2f + 2.6f * ht + 4.2f * burst,
                        2.1f + .8f * ht + 1.1f * burst,
                        0xFFFFF6E5);
            }
        }

        // Artisan frosted-glass & champagne-brass center medallion
        glass.drawFrostedCircle(
                c, cx, cy, 29f, GlassPreset.HUD_PILL, 0f, 0f, StarlampDraw.ACCENT_GOLD);
        c.drawCircle(cx, cy, 24.5f, d.stroke(0x36E4C98E, 0.85f));
        d.drawIconStarlamp(c, cx, cy, 16.5f, StarlampDraw.ACCENT_GOLD, 0xFFFFF8E6);

        c.restore();
        c.restoreToCount(layer);
    }

    /** Modal 2 (Static preview overload). */
    public static void renderWheelJudgeCard(Canvas c, StarlampDraw d, float cx, float cy) {
        renderWheelJudgeCard(c, d, null, cx, cy, -22f, 1f);
    }

    /** Modal 2 (Static preview overload with glass). */
    public static void renderWheelJudgeCard(
            Canvas c, StarlampDraw d, StarlampGlass glass, float cx, float cy) {
        renderWheelJudgeCard(c, d, glass, cx, cy, -22f, 1f);
    }

    /** Modal 2 (Backward-compatible live overload). */
    public static void renderWheelJudgeCard(
            Canvas c, StarlampDraw d, float cx, float cy, float rotationDeg) {
        renderWheelJudgeCard(c, d, null, cx, cy, rotationDeg, 1f);
    }

    /** Modal 2 (Full Animated, without explicit glass). */
    public static void renderWheelJudgeCard(
            Canvas c, StarlampDraw d, float cx, float cy, float rotationDeg, float openT) {
        renderWheelJudgeCard(c, d, null, cx, cy, rotationDeg, openT);
    }

    /** Modal 2 (Full Animated): 黄铜冬驿幸运大转盘 (+2 / +0 / +4 / +8) with HUB frosted brass bezel. */
    public static void renderWheelJudgeCard(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float cx,
            float cy,
            float rotationDeg,
            float openT) {
        renderWheelJudgeCard(c, d, glass, cx, cy, rotationDeg, openT, 0);
    }

    public static void renderWheelJudgeCard(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float cx,
            float cy,
            float rotationDeg,
            float openT,
            float ratchet) {
        if (glass == null) {
            try (StarlampGlass fallback = new StarlampGlass()) {
                renderWheelJudgeCardInternal(c, d, fallback, cx, cy, rotationDeg, openT, ratchet);
            }
            return;
        }
        renderWheelJudgeCardInternal(c, d, glass, cx, cy, rotationDeg, openT, ratchet);
    }

    private static final String[] WHEEL_LABELS = {"+2", "+0", "+4", "+8"};

    private static void renderWheelJudgeCardInternal(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float cx,
            float cy,
            float rotationDeg,
            float openT,
            float ratchet) {
        float open = clamp01(openT);
        if (open <= 0.01f) return;
        float r = 114f;
        float sc = 0.62f + 0.38f * easeOutBack(open);
        int layer =
                StarlampDraw.saveLayerAlpha(
                        c,
                        Rect.makeXYWH(cx - r - 76f, cy - r - 76f, (r + 76f) * 2f, (r + 76f) * 2f),
                        clamp01(open * 1.3f));
        if (open > 0.02f && open < 0.92f) {
            c.drawCircle(
                    cx,
                    cy,
                    r + 10f + open * 36f,
                    d.stroke(
                            StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD, (1f - open) * 0.62f),
                            1.8f));
        }
        c.save();
        c.translate(cx, cy);
        c.scale(sc, sc);
        c.translate(-cx, -cy);

        // HUB frosted-glass outer bezel + refined champagne-brass rims
        glass.drawFrostedCircle(
                c,
                cx,
                cy,
                r + 16f,
                GlassPreset.HUD_DRAWER,
                0f,
                0f,
                StarlampDraw.withAlpha(StarlampDraw.ACCENT_GOLD, 0.74f));
        c.drawCircle(cx, cy, r + 11f, d.stroke(0x4CE4C98E, 1.1f));

        String[] labels = WHEEL_LABELS;
        int[] cols = {
            CardColor.FROST.primary,
            CardColor.PINE.primary,
            CardColor.AMBER.primary,
            CardColor.CRIMSON.primary
        };

        for (int i = 0; i < 4; i++) {
            float sa = rotationDeg - 90f + i * 90f;
            Rect box = Rect.makeXYWH(cx - r, cy - r, r * 2f, r * 2f);
            c.drawArc(
                    box.getLeft(),
                    box.getTop(),
                    box.getRight(),
                    box.getBottom(),
                    sa,
                    90f,
                    true,
                    d.fill(cols[i]));
            c.drawArc(
                    box.getLeft(),
                    box.getTop(),
                    box.getRight(),
                    box.getBottom(),
                    sa,
                    90f,
                    true,
                    d.stroke(StarlampDraw.ACCENT_GOLD, 1.85f));

            c.drawArc(
                    cx - r + 5,
                    cy - r + 5,
                    cx + r - 5,
                    cy + r - 5,
                    sa + 3,
                    84,
                    false,
                    d.stroke(0x60FFF6E2, .95f));
            float mid = (float) Math.toRadians(sa + 45f);
            float tx = cx + (float) Math.cos(mid) * (r * 0.56f);
            float ty = cy + (float) Math.sin(mid) * (r * 0.56f);
            d.drawInkCentered(c, labels[i], tx + 1.2f, ty + 1.8f, 28f, true, true, 0x6008101A);
            d.drawInkCentered(c, labels[i], tx, ty, 28f, true, true, 0xFFFFFFFF);
        }

        // Subtle rotating brass perimeter studs
        for (int i = 0; i < 8; i++) {
            double ang = Math.toRadians(rotationDeg + i * 45f);
            float sx = cx + (float) Math.cos(ang) * (r + 6.5f);
            float sy = cy + (float) Math.sin(ang) * (r + 6.5f);
            c.drawCircle(sx, sy, 2.5f, d.fill(StarlampDraw.ACCENT_GOLD));
            c.drawCircle(sx - 0.5f, sy - 0.5f, 0.9f, d.fill(0xFFFFF8E4));
        }

        // Center frosted hub medallion
        glass.drawFrostedCircle(
                c, cx, cy, 23f, GlassPreset.HUD_PILL, 0f, 0f, StarlampDraw.ACCENT_GOLD);
        c.drawCircle(cx, cy, 19f, d.stroke(0x36E4C98E, 0.85f));
        d.drawIconStarlamp(c, cx, cy, 11.5f, StarlampDraw.ACCENT_ICE, 0xFFFFF8E6);

        // The pointer flexes past a stud, then springs back before the result is read.
        c.save();
        StarlampDraw.rotateAround(c, -13 * ratchet * ratchet, cx, cy - r - 11.5f);
        // Refined shadowed top pointer needle with brass rivet
        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(cx, cy - r + 15f);
            pb.lineTo(cx - 11.5f, cy - r - 18f);
            pb.lineTo(cx, cy - r - 13f);
            pb.lineTo(cx + 11.5f, cy - r - 18f);
            pb.closePath();
            try (Path ptr = pb.build();
                    MaskFilter mf = MaskFilter.makeBlur(FilterBlurMode.NORMAL, 4.5f)) {
                c.save();
                c.translate(0f, 3f);
                Paint sp = d.fill(0x70040A14);
                sp.setMaskFilter(mf);
                c.drawPath(ptr, sp);
                sp.setMaskFilter(null);
                c.restore();

                c.drawPath(ptr, d.fill(0xFFF4ECDA));
                c.drawPath(ptr, d.stroke(StarlampDraw.ACCENT_GOLD_DIM, 1.5f));
                c.drawCircle(cx, cy - r - 11.5f, 3.0f, d.fill(StarlampDraw.ACCENT_GOLD));
            }
        }
        c.restore();

        c.restore();
        c.restoreToCount(layer);
    }

    /** Modal 3 (Static preview overload). */
    public static void renderStarTideJudgeCard(Canvas c, StarlampDraw d, float cx, float cy) {
        renderStarTideJudgeCard(c, d, null, cx, cy, 58f, 1f);
    }

    /** Modal 3 (Static preview overload with glass). */
    public static void renderStarTideJudgeCard(
            Canvas c, StarlampDraw d, StarlampGlass glass, float cx, float cy) {
        renderStarTideJudgeCard(c, d, glass, cx, cy, 58f, 1f);
    }

    /** Modal 3 (Backward-compatible live overload). */
    public static void renderStarTideJudgeCard(
            Canvas c, StarlampDraw d, float cx, float cy, float needleAngleDeg) {
        renderStarTideJudgeCard(c, d, null, cx, cy, needleAngleDeg, 1f);
    }

    /** Modal 3 (Full Animated, without explicit glass). */
    public static void renderStarTideJudgeCard(
            Canvas c, StarlampDraw d, float cx, float cy, float needleAngleDeg, float openT) {
        renderStarTideJudgeCard(c, d, null, cx, cy, needleAngleDeg, openT);
    }

    /** Modal 3 (Full Animated): 星潮 50% 安全判定盘 — TOP Safe (Pine), BOTTOM Danger (Crimson). */
    public static void renderStarTideJudgeCard(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float cx,
            float cy,
            float needleAngleDeg,
            float openT) {
        if (glass == null) {
            try (StarlampGlass fallback = new StarlampGlass()) {
                renderStarTideJudgeCardInternal(c, d, fallback, cx, cy, needleAngleDeg, openT);
            }
            return;
        }
        renderStarTideJudgeCardInternal(c, d, glass, cx, cy, needleAngleDeg, openT);
    }

    private static void renderStarTideJudgeCardInternal(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float cx,
            float cy,
            float needleAngleDeg,
            float openT) {
        float open = clamp01(openT);
        if (open <= 0.01f) return;
        float r = 114f;
        float sc = 0.62f + 0.38f * easeOutBack(open);
        int layer =
                StarlampDraw.saveLayerAlpha(
                        c,
                        Rect.makeXYWH(cx - r - 76f, cy - r - 76f, (r + 76f) * 2f, (r + 76f) * 2f),
                        clamp01(open * 1.3f));
        if (open > 0.02f && open < 0.92f) {
            c.drawCircle(
                    cx,
                    cy,
                    r + 10f + open * 36f,
                    d.stroke(
                            StarlampDraw.withAlpha(StarlampDraw.ACCENT_ICE, (1f - open) * 0.62f),
                            1.8f));
        }
        c.save();
        c.translate(cx, cy);
        c.scale(sc, sc);
        c.translate(-cx, -cy);

        // HUB frosted-glass ice-brass outer bezel
        glass.drawFrostedCircle(
                c,
                cx,
                cy,
                r + 15f,
                GlassPreset.HUD_DRAWER,
                0f,
                0f,
                StarlampDraw.withAlpha(StarlampDraw.ACCENT_ICE, 0.68f));
        c.drawCircle(cx, cy, r + 10f, d.stroke(0x3CE4C98E, 0.95f));

        Rect box = Rect.makeXYWH(cx - r, cy - r, r * 2f, r * 2f);
        c.drawArc(
                box.getLeft(),
                box.getTop(),
                box.getRight(),
                box.getBottom(),
                -180f,
                180f,
                true,
                d.fill(CardColor.PINE.primary));
        c.drawArc(
                box.getLeft(),
                box.getTop(),
                box.getRight(),
                box.getBottom(),
                0f,
                180f,
                true,
                d.fill(CardColor.CRIMSON.primary));
        c.drawLine(cx - r, cy, cx + r, cy, d.stroke(StarlampDraw.ACCENT_GOLD, 2.2f));
        c.drawCircle(cx, cy, r, d.stroke(StarlampDraw.ACCENT_GOLD, 2.0f));

        d.drawTextCenteredWithSoftGlow(
                c, "安全", cx, cy - r * 0.50f, 20f, true, false, 0xFFFFFFFF, 0x80081410, 3.0f);
        d.drawTextCenteredWithSoftGlow(
                c, "危险", cx, cy + r * 0.50f, 20f, true, false, 0xFFFFFFFF, 0x801A0808, 3.0f);

        // Refined faceted champagne-gold compass needle with soft drop shadow
        c.save();
        StarlampDraw.rotateAround(c, needleAngleDeg, cx, cy);
        try (PathBuilder fullPb = new PathBuilder();
                PathBuilder rightPb = new PathBuilder()) {
            fullPb.moveTo(cx, cy - r * 0.84f);
            fullPb.lineTo(cx - 8.2f, cy);
            fullPb.lineTo(cx, cy + 24f);
            fullPb.lineTo(cx + 8.2f, cy);
            fullPb.closePath();

            rightPb.moveTo(cx, cy - r * 0.84f);
            rightPb.lineTo(cx + 8.2f, cy);
            rightPb.lineTo(cx, cy + 24f);
            rightPb.closePath();

            try (Path needle = fullPb.build();
                    Path rightFacet = rightPb.build();
                    MaskFilter mf = MaskFilter.makeBlur(FilterBlurMode.NORMAL, 4.5f)) {
                c.save();
                c.translate(0f, 3f);
                Paint sp = d.fill(0x6C040A14);
                sp.setMaskFilter(mf);
                c.drawPath(needle, sp);
                sp.setMaskFilter(null);
                c.restore();

                c.drawPath(needle, d.fill(0xFFF6E2AE));
                c.drawPath(rightFacet, d.fill(0xFFD5B16A));
                c.drawPath(needle, d.stroke(0xCC442C12, 1.2f));
            }
        }
        c.restore();

        // Center frosted medallion
        glass.drawFrostedCircle(
                c, cx, cy, 17f, GlassPreset.HUD_PILL, 0f, 0f, StarlampDraw.ACCENT_ICE);
        d.drawIconStarlamp(c, cx, cy, 8.8f, StarlampDraw.ACCENT_GOLD, 0xFFFFF8E6);

        c.restore();
        c.restoreToCount(layer);
    }

    // =========================================================================
    // Lobby & Match Result Folio Delegation -> StarlampFolioRenderer
    // =========================================================================

    /** Static-preview overload for Lobby Folio. */
    public static void renderLobbyFolio(
            Canvas c, StarlampDraw d, float x, float y, List<LobbySeat> seats) {
        StarlampFolioRenderer.renderLobbyFolio(c, d, null, x, y, seats);
    }

    /** Full Lobby Folio overload without explicit glass. */
    public static void renderLobbyFolio(
            Canvas c,
            StarlampDraw d,
            float x,
            float y,
            List<LobbySeat> seats,
            LobbyAnimState anim) {
        StarlampFolioRenderer.renderLobbyFolio(c, d, null, x, y, seats, anim);
    }

    /** Full Lobby Folio delegation with live/offline frosted glass. */
    public static void renderLobbyFolio(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            float x,
            float y,
            List<LobbySeat> seats,
            LobbyAnimState anim) {
        StarlampFolioRenderer.renderLobbyFolio(c, d, glass, x, y, seats, anim);
    }

    /** Static-preview overload for Match Result Folio. */
    public static void renderResultFolio(
            Canvas c,
            StarlampDraw d,
            float x,
            float y,
            List<ResultEntry> entries,
            StarlampCard winningCard,
            int totalRounds,
            String durationText) {
        StarlampFolioRenderer.renderResultFolio(
                c, d, null, x, y, entries, winningCard, totalRounds, durationText);
    }

    /** Full Match Result Folio overload without explicit glass. */
    public static void renderResultFolio(
            Canvas c,
            StarlampDraw d,
            float x,
            float y,
            List<ResultEntry> entries,
            StarlampCard winningCard,
            int totalRounds,
            String durationText,
            ResultAnimState anim) {
        StarlampFolioRenderer.renderResultFolio(
                c, d, null, x, y, entries, winningCard, totalRounds, durationText, anim);
    }

    /** Full Match Result Folio delegation with live/offline frosted glass. */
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
        StarlampFolioRenderer.renderResultFolio(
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

    // =========================================================================
    // Top-Right Slide-In HUB State Toasts
    // =========================================================================

    /** Backward-compatible toast overload without explicit glass. */
    public static void renderStateToasts(
            Canvas c, StarlampDraw d, int viewportW, List<ToastCardState> toasts) {
        renderStateToasts(c, d, null, viewportW, toasts);
    }

    /**
     * Renders sleek HUB-style top-right frosted-glass notification cards with clipped 3px left
     * accent spine, frosted icon circle, and refined 2-line hierarchy.
     */
    public static void renderStateToasts(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            int viewportW,
            List<ToastCardState> toasts) {
        if (toasts == null || toasts.isEmpty()) return;
        if (glass == null) {
            try (StarlampGlass fallback = new StarlampGlass()) {
                renderStateToastsInternal(c, d, fallback, viewportW, toasts);
            }
            return;
        }
        renderStateToastsInternal(c, d, glass, viewportW, toasts);
    }

    private static void renderStateToastsInternal(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            int viewportW,
            List<ToastCardState> toasts) {
        float cardW = 248f;
        float cardH = 56f;
        float baseRightX = viewportW - cardW - 24f;
        float baseY = 28f;

        for (ToastCardState t : toasts) {
            float alpha = clamp01(t.alpha());
            if (alpha <= 0.01f) continue;

            float slide = clamp01(t.slideProgress());
            float x = baseRightX + (1.0f - slide) * (cardW + 56f);
            float y = baseY + t.yOffset();
            int accent = t.accentArgb();

            int layer =
                    StarlampDraw.saveLayerAlpha(
                            c, Rect.makeXYWH(x - 24f, y - 16f, cardW + 48f, cardH + 40f), alpha);

            // HUB frosted toast card + clipped 3px left accent spine
            glass.drawToastSurface(c, x, y, cardW, cardH, StarlampDraw.R_TOAST, accent);

            // Restrained accent ambient glow behind icon clipped to rounded card
            c.save();
            c.clipRRect(RRect.makeXYWH(x, y, cardW, cardH, StarlampDraw.R_TOAST), true);
            d.drawGlowCircle(
                    c,
                    x + 28f,
                    y + cardH * 0.5f,
                    48f,
                    StarlampDraw.withAlpha(accent, 0.14f),
                    0x00000000);
            c.restore();

            // Clean 28px frosted icon medallion
            float icx = x + 28f;
            float icy = y + cardH * 0.5f;
            c.drawCircle(icx, icy, 14f, d.fill(0x70111E2B));
            c.drawCircle(icx, icy, 14f, d.stroke(StarlampDraw.withAlpha(accent, 0.55f), 1.0f));
            drawToastIcon(c, d, icx, icy, t.kind(), accent);

            // Crisp 2-line HUB typography hierarchy
            float tx = x + 52f;
            boolean hasDetail = t.detail() != null && !t.detail().isEmpty();
            if (hasDetail) {
                d.drawTextLeft(c, t.title(), tx, y + 25f, 13.5f, true, StarlampDraw.INK_PRIMARY);
                d.drawTextLeft(c, t.detail(), tx, y + 43f, 11f, false, StarlampDraw.INK_MUTED);
            } else {
                d.drawTextLeft(c, t.title(), tx, y + 33f, 14f, true, StarlampDraw.INK_PRIMARY);
            }

            c.restoreToCount(layer);
        }
    }

    private static void drawToastIcon(
            Canvas c, StarlampDraw d, float cx, float cy, int kind, int accent) {
        switch (kind) {
            case 2 -> { // TOAST_SKIP
                c.drawCircle(cx, cy, 6.2f, d.stroke(accent, 1.6f));
                c.drawLine(cx - 4.2f, cy - 4.2f, cx + 4.2f, cy + 4.2f, d.stroke(accent, 1.6f));
            }
            case 3 -> { // TOAST_REVERSE
                d.drawIconDirectionArc(c, cx, cy, 6.4f, -145f, 125f, false, accent, 1.45f);
                d.drawIconDirectionArc(c, cx, cy, 6.4f, 35f, 125f, false, accent, 1.45f);
            }
            case 4 -> { // TOAST_DRAW_TWO
                d.drawInkCentered(c, "+2", cx, cy, 10.5f, true, true, StarlampDraw.INK_PRIMARY);
            }
            case 5 -> { // TOAST_AUTO_DRAW
                d.drawIconCardSilhouette(c, cx, cy, 13.5f, 0xFF1F334A, accent, false);
            }
            case 6 -> { // TOAST_WILD_COLOR
                c.drawCircle(cx, cy, 6.4f, d.fill(accent));
                c.drawCircle(cx, cy, 6.4f, d.stroke(0xCCFFFFFF, 1.0f));
                d.drawStarSparkle(c, cx, cy, 3.6f, 1.2f, 0xFFFFFFFF);
            }
            case 7 -> { // TOAST_WHEEL
                c.drawCircle(cx, cy, 6.6f, d.stroke(StarlampDraw.ACCENT_GOLD, 1.4f));
                c.drawLine(cx - 5.8f, cy, cx + 5.8f, cy, d.stroke(accent, 1.05f));
                c.drawLine(cx, cy - 5.8f, cx, cy + 5.8f, d.stroke(accent, 1.05f));
                c.drawCircle(cx, cy, 2.0f, d.fill(StarlampDraw.INK_PRIMARY));
            }
            case 8 -> { // TOAST_STARTIDE
                d.drawIconStarlamp(c, cx, cy, 7.6f, accent, 0xFFFFF8E6);
            }
            default -> { // TOAST_TURN
                d.drawIconStarlamp(c, cx, cy, 7.8f, accent, 0xFFFFF8E6);
            }
        }
    }

    // =========================================================================
    // Transparent Spatial Opponent Tag & Self Countdown / Action Confirm Pill
    // =========================================================================

    /**
     * Renders the active opponent's ultra-lightweight transparent-background tabletop tag right in
     * front of their physical chair position (Left / Top-Center / Right): "玩家名字 [小牌图标] × 几", plus
     * optional tiny clockwise countdown ring when that seat is in a buffer pause.
     */
    public static void renderSpatialActivePlayerTag(
            Canvas c,
            StarlampDraw d,
            int viewportW,
            int viewportH,
            int relativeOffset,
            String playerName,
            int cardCount,
            float alpha,
            boolean showRing,
            float ringProgress) {
        float a = clamp01(alpha);
        if (a <= 0.01f || playerName == null || playerName.isEmpty()) return;
        if (relativeOffset < 1 || relativeOffset > 3) return;

        float cx;
        float cy;
        if (relativeOffset == 1) {
            cx = viewportW * 0.255f;
            cy = viewportH * 0.445f;
        } else if (relativeOffset == 2) {
            cx = viewportW * 0.50f;
            cy = viewportH * 0.245f;
        } else {
            cx = viewportW * 0.745f;
            cy = viewportH * 0.445f;
        }

        float nameSize = 18.0f;
        float countSize = 17.0f;
        String countText = "×" + cardCount;
        float nameW = d.measureText(playerName, nameSize, true, false);
        float iconW = 16.5f;
        float countW = d.measureText(countText, countSize, true, true);
        float ringSpace = showRing ? 28f : 0f;
        float totalW = nameW + 10f + iconW + 6f + countW + ringSpace;
        float startX = cx - totalW * 0.5f;

        int layer =
                StarlampDraw.saveLayerAlpha(
                        c, Rect.makeXYWH(startX - 28f, cy - 30f, totalW + 56f, 60f), a);

        // Soft contrast halo behind transparent text (zero heavy box background!)
        d.drawTextLeftWithSoftGlow(
                c,
                playerName,
                startX,
                cy + 6f,
                nameSize,
                true,
                false,
                0xFFF6F2E8,
                0xCC060D16,
                3.6f);

        // Refined miniature card emblem with subtle drop shadow
        float icx = startX + nameW + 10f + iconW * 0.5f;
        d.fillShadowRRect(c, icx - 6.5f, cy - 9.5f, 13f, 19f, 2.4f, 0f, 2f, 4.5f, 0x80040A14);
        int cardBorder = (cardCount == 1) ? StarlampDraw.ACCENT_CORAL : 0xFFF2E6CE;
        d.drawIconCardSilhouette(c, icx, cy, 19f, 0xFF1F344C, cardBorder, cardCount >= 2);

        float ctx = startX + nameW + 10f + iconW + 6f;
        int countCol = (cardCount == 1) ? StarlampDraw.ACCENT_CORAL : StarlampDraw.ACCENT_GOLD;
        d.drawTextLeftWithSoftGlow(
                c, countText, ctx, cy + 6f, countSize, true, true, countCol, 0xCC060D16, 3.4f);

        if (showRing) {
            drawSmallCountdownRing(
                    c, d, ctx + countW + 17f, cy, 10.5f, ringProgress, StarlampDraw.ACCENT_GOLD);
        }
        c.restoreToCount(layer);
    }

    /** Exact hit-test bounds for the floating action confirm pill above the bottom fan hand. */
    public static Rect floatingConfirmButtonRect(int viewportW, int viewportH) {
        float bw = 196f;
        float bh = 44f;
        return Rect.makeXYWH(viewportW * 0.5f - bw * 0.5f, viewportH - 284f, bw, bh);
    }

    /** Backward-compatible overload without explicit glass. */
    public static void renderFloatingActionConfirmButton(
            Canvas c,
            StarlampDraw d,
            int viewportW,
            int viewportH,
            String label,
            int accentArgb,
            float ringProgress,
            float openT,
            float hoverT) {
        renderFloatingActionConfirmButton(
                c, d, null, viewportW, viewportH, label, accentArgb, ringProgress, openT, hoverT);
    }

    /**
     * Renders the sleek HUB frosted-glass confirm capsule above the player's hand during PRE_DRAW /
     * PRE_WHEEL / PRE_STARTIDE buffers: clear action text on the left + silky clockwise countdown
     * ring on the right.
     */
    public static void renderFloatingActionConfirmButton(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            int viewportW,
            int viewportH,
            String label,
            int accentArgb,
            float ringProgress,
            float openT,
            float hoverT) {
        float open = clamp01(openT);
        if (open <= 0.01f || label == null || label.isEmpty()) return;
        if (glass == null) {
            try (StarlampGlass fallback = new StarlampGlass()) {
                renderFloatingActionConfirmButtonInternal(
                        c,
                        d,
                        fallback,
                        viewportW,
                        viewportH,
                        label,
                        accentArgb,
                        ringProgress,
                        open,
                        hoverT);
            }
            return;
        }
        renderFloatingActionConfirmButtonInternal(
                c, d, glass, viewportW, viewportH, label, accentArgb, ringProgress, open, hoverT);
    }

    private static void renderFloatingActionConfirmButtonInternal(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            int viewportW,
            int viewportH,
            String label,
            int accentArgb,
            float ringProgress,
            float open,
            float hoverT) {
        Rect r = floatingConfirmButtonRect(viewportW, viewportH);
        float bw = r.getWidth();
        float bh = r.getHeight();
        float cx = r.getLeft() + bw * 0.5f;
        float cy = r.getTop() + bh * 0.5f;
        float hover = clamp01(hoverT);
        float sc = (0.84f + 0.16f * easeOutBack(open)) * (1f + 0.028f * hover);

        int layer =
                StarlampDraw.saveLayerAlpha(
                        c,
                        Rect.makeXYWH(r.getLeft() - 32f, r.getTop() - 28f, bw + 64f, bh + 60f),
                        clamp01(open * 1.3f));
        c.save();
        c.translate(cx, cy - 2.0f * hover);
        c.scale(sc, sc);
        c.translate(-cx, -cy);

        int rimCol =
                StarlampDraw.lerpColor(
                        StarlampDraw.withAlpha(accentArgb, 0.72f),
                        StarlampDraw.ACCENT_GOLD_ACTIVE,
                        hover);
        glass.drawFrostedSurface(
                c,
                r.getLeft(),
                r.getTop(),
                bw,
                bh,
                StarlampDraw.pillRadius(bh),
                GlassPreset.HUD_PILL,
                hover,
                0f,
                rimCol);

        d.drawIconStarlamp(c, r.getLeft() + 22f, cy, 5.4f + 0.6f * hover, accentArgb, 0xFFFFF8E6);
        d.drawTextLeft(
                c, label, r.getLeft() + 36f, cy + 5.2f, 14.5f, true, StarlampDraw.INK_PRIMARY);

        drawSmallCountdownRing(c, d, r.getRight() - 24f, cy, 11.5f, ringProgress, accentArgb);

        c.restore();
        c.restoreToCount(layer);
    }

    /** Backward-compatible overload without explicit glass. */
    public static void renderSelfCountdownBadge(
            Canvas c,
            StarlampDraw d,
            int viewportW,
            int viewportH,
            float progress,
            String caption,
            int accentArgb) {
        renderSelfCountdownBadge(c, d, null, viewportW, viewportH, progress, caption, accentArgb);
    }

    /**
     * Passive state, with the same clock as action buttons and no clickable affordance.
     */
    public static void renderSelfCountdownBadge(
            Canvas c,
            StarlampDraw d,
            StarlampGlass glass,
            int viewportW,
            int viewportH,
            float progress,
            String caption,
            int accentArgb) {
        float x = viewportW * .5f;
        float y = viewportH - 270f;
        if (caption == null || caption.isEmpty()) {
            drawSmallCountdownRing(c, d, x, y, 12, progress, accentArgb);
            return;
        }
        float half = 39 + d.measureText(caption, 15, true, false) * .5f;
        d.fillChamfered(c, x - half, y - 19, 2 * half, 38, 11, 0xF2101D35);
        d.strokeChamfered(
                c,
                x - half,
                y - 19,
                2 * half,
                38,
                11,
                StarlampDraw.withAlpha(accentArgb, .80f),
                1.1f);
        drawSmallCountdownRing(c, d, x - half + 21, y, 10.5f, progress, accentArgb);
        StarlampMotionArt.star(c, d, x - half + 21, y, 4.6f, .96f, accentArgb);
        d.drawTextCentered(c, caption, x + 8, y, 15, true, false, 0xFFFFF4DC);
        StarlampMotionArt.star(c, d, x + half - 15, y, 3.9f, .88f, accentArgb);
    }

    /** Small standalone silky clockwise filling countdown ring. */
    public static void drawSmallCountdownRing(
            Canvas c, StarlampDraw d, float cx, float cy, float r, float progress, int accentArgb) {
        float p = clamp01(progress);
        c.drawCircle(cx, cy, r + 2.2f, d.fill(0x98101C28));
        c.drawCircle(cx, cy, r, d.stroke(0x32C4D7E8, 2.0f));
        float sweep = 360f * p;
        if (sweep > 1.0f) {
            Rect box = Rect.makeXYWH(cx - r, cy - r, r * 2f, r * 2f);
            c.drawArc(
                    box.getLeft(),
                    box.getTop(),
                    box.getRight(),
                    box.getBottom(),
                    -90f,
                    sweep,
                    false,
                    d.stroke(accentArgb, 2.4f));
            double tipRad = Math.toRadians(-90.0 + sweep);
            float tx = cx + (float) Math.cos(tipRad) * r;
            float ty = cy + (float) Math.sin(tipRad) * r;
            c.drawCircle(tx, ty, 2.1f, d.fill(0xFFFFF8E4));
        }
    }

    // =========================================================================
    // Fallback Pixel Avatars (When Player Skin Head Is Unavailable / AI Friends)
    // =========================================================================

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
}

/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client;

import cn.pixelmc.starlampcards.client.ui.StarlampDeal;
import cn.pixelmc.starlampcards.client.ui.StarlampDial;
import cn.pixelmc.starlampcards.client.ui.StarlampDraw;
import cn.pixelmc.starlampcards.client.ui.StarlampFan;
import cn.pixelmc.starlampcards.client.ui.StarlampFinale;
import cn.pixelmc.starlampcards.client.ui.StarlampFolioRenderer;
import cn.pixelmc.starlampcards.client.ui.StarlampGlass;
import cn.pixelmc.starlampcards.client.ui.StarlampInteraction;
import cn.pixelmc.starlampcards.client.ui.StarlampLanding;
import cn.pixelmc.starlampcards.client.ui.StarlampMotionArt;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.AvatarKind;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.BubbleVisual;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.CompassSeat;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.FlyingCardVisual;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.HudAnimState;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.HudState;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.LobbyAnimState;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.LobbySeat;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.RenderedHandCard;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.ResultAnimState;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.ResultEntry;
import cn.pixelmc.starlampcards.client.ui.StarlampOverlayRenderer.ToastCardState;
import cn.pixelmc.starlampcards.client.ui.StarlampTableProjection;
import cn.pixelmc.starlampcards.client.ui.StarlampTurnSignal;
import cn.pixelmc.starlampcards.entity.StarlampSeatEntity;
import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.BufferKind;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.MatchPhase;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.RankSummary;
import cn.pixelmc.starlampcards.network.StarlampNetwork;
import cn.pixelmc.starlampcards.network.StarlampNetwork.ActionType;
import cn.pixelmc.starlampcards.network.TableSnapshot;
import cn.pixelmc.starlampcards.network.TableSnapshot.PublicSeat;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.types.Rect;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Live first-person transparent Skija Screen for Starlamp Cards (星灯纸牌).
 *
 * <ul>
 *   <li>Auto-aligns seated player's camera yaw/headRot squarely toward the octagonal table center
 *       with a comfortable 35° downward pitch so the 3D discard pile sits cleanly above the hand.
 *   <li>HUB-calibrated modal proportions (52–55% height, 48–54% width) with single-source-of-truth
 *       hit-testing, host permission controls, <2-player disabled start state, and smooth button
 *       hover lifts.
 *   <li>Physical drag-to-play hand gesture (zero single-click accidental plays): hover spring lift
 *       + neighbor spread, 1:1 cursor tracking with velocity tilt, remaining cards closing the gap,
 *       golden table release halo, flying card arc to center, or elastic snap-back with soft shake.
 *   <li>dt-driven zero-jump animation across every phase, compass ring, bubble drawer, color wheel,
 *       and staggered match chronicle.
 * </ul>
 */
public final class StarlampTableScreen extends Screen {
    private static final int VIRTUAL_H = 740;
    private static final float FOLIO_W = StarlampOverlayRenderer.FOLIO_W;
    private static final float FOLIO_H = StarlampOverlayRenderer.FOLIO_H;
    private static final float TARGET_CAMERA_PITCH = 35.0f;
    private static final float DRAG_ACTIVATE_DIST = 5.0f;
    private static final long SEAT_ACTION_COOLDOWN_MS = 220L;

    private static final String[] SEAT_SHORT = {"北", "东", "南", "西"};
    private static final String[] SEAT_TITLE = {"北席", "东席", "南席", "西席"};

    private final BlockPos tablePos;
    private StarlampSkijaBlitter blitter;

    private int virtualW = 1672;
    private float lastMouseVx = 836f;
    private float lastMouseVy = 470f;
    private long lastFrameNs = 0L;
    private float clockSec = 0f;

    // Camera alignment state
    private boolean cameraSnapped = false;
    private boolean sawSeat;
    private int mountWaitTicks;
    private static final int MOUNT_GRACE_TICKS = 40;

    // Phase & modal transition animations
    private MatchPhase prevPhase = null;
    private float modalEnterT = 0f;
    private float scrimAlpha = 0f;
    private float hudEnterAlpha = 0f;
    private float resultElapsed = 0f;
    private String durationLabel = "";
    private boolean rematchPending;
    private double rematchAt;

    // Lobby animation & hover state
    private final float[] lobbySeatBtnHover = new float[4];
    private final float[] lobbySeatPopT = {1f, 1f, 1f, 1f};
    private final LobbySeat[] lastLobbySeats = new LobbySeat[4];
    private final LobbySeat[] prevLobbySeats = new LobbySeat[4];
    private final long[] lastSeatActionMs = new long[4];
    private float lobbyCloseHover = 0f;
    private float lobbyLeaveHover = 0f;
    private float lobbyStartHover = 0f;

    // Result hover state
    private float resultCloseHover = 0f;
    private float resultLeaveHover = 0f;
    private float resultRematchHover = 0f;

    // Compass & active turn animation state
    private int lastActiveWorldSeat = -1;
    private CompassSeat prevActivePlaqueSeat = null;
    private float plaqueSwapT = 1f;
    private float compassRingAngleDeg = 90f;
    private boolean hasCompassRingAngle = false;
    private int blendedSuitColor = StarlampOverlayRenderer.DIAMOND_ICE;
    private boolean suitColorInit = false;
    private float dirBlend = 1f;
    private boolean dirBlendInit = false;
    private int lastPendingStack = 0;
    private boolean lastStarTide = false;
    private float centerBadgeScale = 1f;
    private final float[] seatActiveT = new float[4];

    // Bubble drawer & speech bubble animations
    private boolean bubbleMenuOpen = false;
    private float bubbleMenuOpenT = 0f;
    private float bubbleBtnHover = 0f;
    private int hoveredBubbleIndex = -1;
    private float bubbleGlideRow = 0f;
    private float bubbleGlideAlpha = 0f;
    private final Map<Integer, BubbleTrack> speechBubbles = new HashMap<>();

    // Color picker & judge dial animations
    private float colorWheelOpenT = 0f;
    private final float[] colorSectorHoverT = new float[4];
    private int hoveredColorSector = -1;
    private long colorPickFlashStartMs = 0L;
    private int colorPickFlashSector = -1;
    private float wheelJudgeOpenT = 0f;
    private float starTideOpenT = 0f;
    private final StarlampDial dial = new StarlampDial();

    // Floating interactive confirm button & spatial active-opponent tag animation state
    private float confirmBtnOpenT = 0f;
    private float confirmBtnHoverT = 0f;
    private String lastConfirmBtnLabel = "";
    private int lastConfirmBtnAccent = StarlampOverlayRenderer.GOLD_BRIGHT;
    private float lastConfirmRingProgress = 0f;
    private float spatialTagAlpha = 0f;
    private int spatialTagRelOffset = -1;
    private String spatialTagName = "";
    private int spatialTagCards = 0;

    // Hand card spring animation & drag-to-play gesture state
    private final List<HandCardAnim> handAnims = new ArrayList<>();
    private final List<FlyingCardAnim> flyingCards = new ArrayList<>();
    private List<StarlampCard> lastSyncedHand = List.of();
    private int hoveredCardIndex = -1;
    private final StarlampFan fan = new StarlampFan();
    private int dragIndex = -1;
    private StarlampCard dragCard = null;
    private boolean dragActive = false;
    private float dragPressVx = 0f;
    private float dragPressVy = 0f;
    private float dragGrabOffsetX = 0f;
    private float dragGrabOffsetY = 0f;
    private float dragPosX = 0f;
    private float dragPosY = 0f;
    private float dragVelX = 0f;
    private float dragAngleDeg = 0f;
    private float playZoneGlow = 0f;
    private float rejectHintAlpha = 0f;
    private String rejectHintText = "";
    private double impactAt = Double.POSITIVE_INFINITY;

    private float remainingFlight() {
        if (flyingCards.isEmpty()) return 0;
        FlyingCardAnim card = flyingCards.get(flyingCards.size() - 1);
        return Math.max(0, card.duration - card.elapsed);
    }

    // The throw plays on release. A table tap belongs at the end of the confirmed flight.
    // Screen-local timing makes leaving the table cancel the pending tap automatically.
    void scheduleLandingSound(boolean ownPlay) {
        float delay = ownPlay ? remainingFlight() : StarlampLanding.PLAY_FLIGHT_SECONDS;
        impactAt = timeSeconds() + Math.max(0, delay - .045f);
    }

    private final StarlampLanding landing = new StarlampLanding();
    private final StarlampInteraction input = new StarlampInteraction();
    private final StarlampTurnSignal lamp = new StarlampTurnSignal();
    private final StarlampTableProjection projection = new StarlampTableProjection();

    public StarlampTableProjection projection() {
        return projection;
    }

    private boolean reduced;
    private float opening = -1;
    private int dealSound = -1;
    private List<CompassSeat> frameSeats = List.of();
    private List<LobbySeat> closingLobby = List.of();
    private LobbyAnimState closingLobbyState;

    public static boolean reducedMotion() {
        return Minecraft.getInstance().options.screenEffectScale().get() <= .01
                || Minecraft.getInstance().options.hideLightningFlash().get();
    }

    public boolean carryingCard(BlockPos pos, int seat) {
        return seat >= 0 && localSeat(pos) == seat && !flyingCards.isEmpty();
    }

    private float lampOpacity = 1f;
    private double leaveArmedUntil;
    private int acceptedIndex = -1;

    private static double timeSeconds() {
        return System.nanoTime() * 1.e-9;
    }

    private boolean leavingExplicitly = false;

    // Top-right slide-in state feedback toasts
    private final List<LiveToast> activeToasts = new ArrayList<>();
    private int lastSeenToastSeq = -1;

    private static final class LiveToast {
        final int kind;
        final int accentArgb;
        final String title;
        final String detail;
        float age = 0f;
        final float holdDuration = 1.75f;
        float yOffset;

        LiveToast(int kind, int accentArgb, String title, String detail, float initialY) {
            this.kind = kind;
            this.accentArgb = accentArgb;
            this.title = title;
            this.detail = detail;
            this.yOffset = initialY;
        }
    }

    private static final class HandCardAnim {
        StarlampCard card;
        float x;
        float y;
        float angleDeg;
        float scale;
        float alpha;
        float hoverT;
        float playReady;
        float playable;
        float wave;
        float flip = 1f;
        float dealDelay;
        float shakeTime;
        boolean newlyDealt;

        HandCardAnim(
                StarlampCard card,
                float x,
                float y,
                float angleDeg,
                float scale,
                float alpha,
                float dealDelay,
                boolean newlyDealt) {
            this.card = card;
            this.x = x;
            this.y = y;
            this.angleDeg = angleDeg;
            this.scale = scale;
            this.alpha = alpha;
            this.dealDelay = dealDelay;
            this.newlyDealt = newlyDealt;
        }
    }

    private static final class FlyingCardAnim {
        final StarlampCard card;
        final float startX;
        final float startY;
        final float targetX;
        final float targetY;
        final float startAngle;
        final float startScale;
        float elapsed;
        final float duration;
        final float drift;

        FlyingCardAnim(
                StarlampCard card,
                float startX,
                float startY,
                float targetX,
                float targetY,
                float startAngle,
                float startScale,
                float velocity,
                boolean reduced) {
            drift = reduced ? 0 : Mth.clamp(velocity * .028f, -42, 42);
            duration = reduced ? .13f : .28f + Math.min(.09f, Math.abs(targetX - startX) * .0002f);
            this.card = card;
            this.startX = startX;
            this.startY = startY;
            this.targetX = targetX;
            this.targetY = targetY;
            this.startAngle = startAngle;
            this.startScale = startScale;
        }
    }

    private static final class BubbleTrack {
        String text = "";
        float alpha = 0f;
        float slideY = 8f;
        boolean active = false;
    }

    public StarlampTableScreen(BlockPos tablePos) {
        super(Component.translatable("block.starlampcards.starlamp_card_table"));
        this.tablePos = tablePos.immutable();
    }

    @Override
    protected void init() {
        super.init();
        if (blitter == null) blitter = StarlampSkijaBlitter.acquire();
        TableSnapshot snap = StarlampClientState.snapshot();
        if (snap != null && snap.tablePos().equals(tablePos)) {
            alignSeatedCamera(snap, 1f, true);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        Minecraft mc = Minecraft.getInstance();
        TableSnapshot snap = StarlampClientState.snapshot();
        if (mc.player == null || snap == null || !shows(snap.tablePos()) || snap.viewerSeat() < 0) {
            mc.setScreen(null);
            return;
        }
        // The custom open packet can precede vanilla's passenger packet, even on localhost.
        // Once attached, close immediately on loss rather than leaving a stale UI on screen.
        if (mc.player.getVehicle() instanceof StarlampSeatEntity seat
                && tablePos.equals(seat.getTablePos())
                && seat.getSeatIndex() == snap.viewerSeat()) {
            sawSeat = true;
        } else if (sawSeat) {
            mc.setScreen(null);
        } else if (++mountWaitTicks >= MOUNT_GRACE_TICKS) {
            onClose();
        }
    }

    public boolean shows(BlockPos pos) {
        return tablePos.equals(pos);
    }

    public int localSeat(BlockPos pos) {
        TableSnapshot view = StarlampClientState.snapshot();
        return shows(pos) && view != null && shows(view.tablePos()) ? view.viewerSeat() : -1;
    }

    @Override
    public void removed() {
        cancelDrag();
        if (blitter != null) {
            blitter.park();
            blitter = null;
        }
        super.removed();
    }

    @Override
    public void onClose() {
        cancelDrag();
        if (!leavingExplicitly) {
            leavingExplicitly = true;
            StarlampNetwork.sendActionToServer(tablePos, ActionType.LEAVE_TABLE, 0, "");
        }
        super.onClose();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (dragIndex >= 0) {
                cancelDrag();
                return true;
            }
            if (bubbleMenuOpen) {
                bubbleMenuOpen = false;
                return true;
            }
            TableSnapshot snap = StarlampClientState.snapshot();
            if (snap != null
                    && snap.phase() != MatchPhase.LOBBY
                    && snap.phase() != MatchPhase.FINISHED
                    && timeSeconds() >= leaveArmedUntil) {
                leaveArmedUntil = timeSeconds() + 2.2;
                pushToast(
                        StarlampMatchEngine.TOAST_TURN,
                        StarlampOverlayRenderer.GOLD_BRIGHT,
                        "再按一次 Esc 离桌",
                        "离桌后将由 AI 接手");
                return true;
            }
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // =========================================================================
    // Coordinate Spaces & HUB-Calibrated Modal Scale
    // =========================================================================

    private void updateVirtualDimensions() {
        Minecraft mc = Minecraft.getInstance();
        int fbW = mc.getWindow().getWidth();
        int fbH = mc.getWindow().getHeight();
        if (fbH <= 0) {
            this.virtualW = 1316;
            return;
        }
        // Locked strictly to physical window aspect ratio (immune to MC GUI Scale setting!)
        int computed = Math.round((float) VIRTUAL_H * fbW / (float) fbH);
        this.virtualW = Math.max(980, Math.min(1960, computed));
    }

    /**
     * Keeps lobby & result folios compact and lightweight (~46-48% viewport height) floating
     * cleanly above the card table without matching the full Hub window size.
     */
    private float computeFolioScale() {
        float byW = (virtualW * 0.46f) / FOLIO_W;
        float byH = (VIRTUAL_H * 0.48f) / FOLIO_H;
        return Math.max(0.50f, Math.min(0.86f, Math.min(byW, byH)));
    }

    private float toVirtualX(double mouseX) {
        return (float) (mouseX * virtualW / Math.max(1.0, this.width));
    }

    private float toVirtualY(double mouseY) {
        return (float) (mouseY * VIRTUAL_H / Math.max(1.0, this.height));
    }

    private float toFolioLocalX(float vx) {
        return (vx - virtualW * 0.5f) / computeFolioScale() + FOLIO_W * 0.5f;
    }

    private float toFolioLocalY(float vy) {
        return (vy - VIRTUAL_H * 0.5f) / computeFolioScale()
                + FOLIO_H * 0.5f
                - StarlampFolioRenderer.entranceOffset(modalEnterT);
    }

    // =========================================================================
    // Camera Auto-Alignment Toward Octagonal Table Center
    // =========================================================================

    private void alignSeatedCamera(TableSnapshot snap, float dt, boolean snapImmediately) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.getVehicle() instanceof StarlampSeatEntity seatEnt)) {
            return;
        }
        float targetYaw;
        if (snap != null && snap.viewerSeat() >= 0 && snap.viewerSeat() < 4) {
            targetYaw = StarlampSeatEntity.seatFacingYaw(snap.viewerSeat());
        } else {
            double dx = (tablePos.getX() + 0.5) - mc.player.getX();
            double dz = (tablePos.getZ() + 0.5) - mc.player.getZ();
            targetYaw =
                    (Math.hypot(dx, dz) > 0.05)
                            ? (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0)
                            : StarlampSeatEntity.seatFacingYaw(seatEnt.getSeatIndex());
        }

        if (snapImmediately || !cameraSnapped) {
            cameraSnapped = true;
            mc.player.setYRot(targetYaw);
            mc.player.yRotO = targetYaw;
            mc.player.setYHeadRot(targetYaw);
            mc.player.yHeadRotO = targetYaw;
            mc.player.setYBodyRot(targetYaw);
            mc.player.yBodyRotO = targetYaw;
            mc.player.setXRot(TARGET_CAMERA_PITCH);
            mc.player.xRotO = TARGET_CAMERA_PITCH;
            return;
        }

        float smooth = dampFactor(16.0f, dt);
        float yawDiff = Mth.wrapDegrees(targetYaw - mc.player.getYRot());
        float newYaw = mc.player.getYRot() + yawDiff * smooth;
        float newPitch = mc.player.getXRot() + (TARGET_CAMERA_PITCH - mc.player.getXRot()) * smooth;

        mc.player.setYRot(newYaw);
        mc.player.setYHeadRot(newYaw);
        mc.player.setYBodyRot(newYaw);
        mc.player.setXRot(newPitch);
    }

    // =========================================================================
    // Frame Update & Rendering
    // =========================================================================

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        TableSnapshot snap = StarlampClientState.snapshot();
        if (snap == null || !snap.tablePos().equals(tablePos)) {
            return;
        }

        long nowNs = System.nanoTime();
        float dt =
                (lastFrameNs == 0L)
                        ? (1f / 60f)
                        : Math.min(
                                0.05f, Math.max(0.0001f, (nowNs - lastFrameNs) / 1_000_000_000f));
        lastFrameNs = nowNs;
        clockSec += dt;

        updateVirtualDimensions();
        float vx = toVirtualX(mouseX);
        float vy = toVirtualY(mouseY);
        lastMouseVx = vx;
        lastMouseVy = vy;

        reduced = reducedMotion();
        alignSeatedCamera(snap, dt, false);
        stepAnimations(snap, vx, vy, dt);

        Minecraft mc = Minecraft.getInstance();
        int fbW = mc.getWindow().getWidth();
        int fbH = mc.getWindow().getHeight();
        blitter.renderAndBlit(
                fbW,
                fbH,
                virtualW,
                VIRTUAL_H,
                this.width,
                this.height,
                (canvas, draw, glass) -> paintFrame(canvas, draw, glass, snap));
    }

    private void stepAnimations(TableSnapshot snap, float vx, float vy, float dt) {
        MatchPhase phase = snap.phase();
        boolean isModalPhase = (phase == MatchPhase.LOBBY || phase == MatchPhase.FINISHED);

        float pitch = dial.update(snap, StarlampClientState.phaseElapsedMs(), dt, reduced);
        if (pitch > 0) StarlampClientState.playWheelTick(Minecraft.getInstance(), pitch);
        boolean dealing =
                StarlampMatchEngine.openingDeal(
                        phase, snap.bufferKind(), snap.totalRounds(), snap.phaseTotalTicks());
        opening = dealing ? StarlampClientState.phaseElapsedMs() * .001f : -1;
        if (!dealing) dealSound = -1;
        if (opening < 0 || opening > .39f || reduced) {
            closingLobby = List.of();
            closingLobbyState = null;
        }
        if (dealing && opening >= StarlampDeal.FIRST_CARD) {
            int n = (int) ((opening - StarlampDeal.FIRST_CARD) / StarlampDeal.INTERVAL);
            if (n > dealSound && n < StarlampMatchEngine.STARTING_HAND_SIZE) {
                dealSound = n;
                if (!reduced || n == 0)
                    StarlampClientState.playDeal(Minecraft.getInstance(), .94f + .025f * n);
            }
        }
        // Phase transitions
        if (phase != prevPhase) {
            boolean wasModal =
                    (prevPhase == null
                            || prevPhase == MatchPhase.LOBBY
                            || prevPhase == MatchPhase.FINISHED);
            if (isModalPhase || wasModal) {
                bubbleMenuOpen = false;
                bubbleMenuOpenT = 0;
                confirmBtnOpenT = wheelJudgeOpenT = starTideOpenT = colorWheelOpenT = 0;
                spatialTagRelOffset = -1;
                spatialTagAlpha = 0;
                colorPickFlashSector = -1;
                speechBubbles.clear();
                lastActiveWorldSeat = -1;
                java.util.Arrays.fill(seatActiveT, 0);
                dirBlendInit = suitColorInit = false;
            }
            if (isModalPhase) {
                modalEnterT = 0f;
                cancelDrag();
                bubbleMenuOpen = false;
                if (phase == MatchPhase.FINISHED) {
                    resultElapsed = reduced || wasModal ? 3f : 0;
                    int secs = snap.elapsedSeconds();
                    durationLabel = String.format("%02d:%02d", secs / 60, secs % 60);
                    rematchPending = false;
                    if (input.hidden() >= 0 && input.hidden() < handAnims.size()) {
                        handAnims.get(input.hidden()).alpha = 0;
                    }
                }
            } else if (wasModal) {
                hudEnterAlpha = 0f;
                hasCompassRingAngle = false;
                prevActivePlaqueSeat = null;
                plaqueSwapT = 1f;
                flyingCards.clear();
                hoveredCardIndex = -1;
                syncHandVisuals(snap.ownHand(), true);
            }
            if (phase == MatchPhase.CHOOSING_COLOR) {
                colorWheelOpenT = 0f;
                bubbleMenuOpen = false;
                java.util.Arrays.fill(colorSectorHoverT, 0);
                colorPickFlashSector = -1;
                cancelDrag();
            }
            if (phase == MatchPhase.WHEEL_SPIN) {
                wheelJudgeOpenT = 0f;
            }
            if (phase == MatchPhase.STARTIDE_SPIN) {
                starTideOpenT = 0f;
            }
            prevPhase = phase;
        }

        double now = timeSeconds();
        if (isModalPhase) impactAt = Double.POSITIVE_INFINITY;
        if (now >= impactAt) {
            StarlampClientState.playSoundCue(
                    Minecraft.getInstance(), StarlampMatchEngine.SoundCue.CARD_PLAY);
            impactAt = Double.POSITIVE_INFINITY;
        }
        landing.update(snap, dt, Math.max(0, remainingFlight() - dt), reduced);
        int sentIndex = input.hidden();
        int restored = input.update(snap, now);
        acceptedIndex =
                sentIndex >= 0
                                && !input.pending()
                                && restored < 0
                                && snap.ownHand().size() < handAnims.size()
                        ? sentIndex
                        : -1;
        if (restored >= 0 && restored < handAnims.size()) {
            handAnims.get(restored).shakeTime = reduced ? 0 : .34f;
            pushToast(
                    StarlampMatchEngine.TOAST_TURN,
                    StarlampOverlayRenderer.GOLD_BRIGHT,
                    "尚未收到出牌确认",
                    "请稍后再试");
        }
        if (dragIndex >= 0
                && (phase != MatchPhase.PLAYING_TURN
                        || snap.activeSeat() != snap.viewerSeat()
                        || !sameCardSequence(lastSyncedHand, snap.ownHand()))) cancelDrag();
        StarlampTurnSignal.Cue cue =
                lamp.update(
                        phase,
                        snap.totalRounds(),
                        snap.activeSeat(),
                        snap.viewerSeat(),
                        snap.ownPlayableMask(),
                        snap.pendingDrawStack(),
                        now);
        if (cue != StarlampTurnSignal.Cue.NONE) {
            StarlampClientState.playTurnYours(
                    Minecraft.getInstance(), cue == StarlampTurnSignal.Cue.REMINDER);
        }
        if (cue == StarlampTurnSignal.Cue.YOUR_TURN) lampOpacity = 1;
        lampOpacity =
                moveTowardSmooth(lampOpacity, (dragActive || input.pending()) ? 0 : 1, 23, dt);
        if (isModalPhase) leaveArmedUntil = 0;

        float targetScrim = isModalPhase ? 1f : 0f;
        scrimAlpha = moveTowardSmooth(scrimAlpha, targetScrim, 12f, dt);

        stepStateToasts(snap, dt);

        if (phase == MatchPhase.LOBBY) {
            modalEnterT = reduced ? 1 : Math.min(1f, modalEnterT + dt / 0.28f);
            stepLobbyAnimations(snap, vx, vy, dt);
            return;
        }
        if (phase == MatchPhase.FINISHED) {
            resultElapsed = reduced ? 3f : Math.min(3, resultElapsed + dt);
            stepFlyingCards(dt);
            modalEnterT = StarlampMotionArt.smooth(resultElapsed, .71f, 1.16f);
            if (rematchPending && timeSeconds() - rematchAt >= 3) rematchPending = false;
            stepResultAnimations(snap, vx, vy, dt);
            return;
        }

        // Active Match HUD animations
        hudEnterAlpha = Math.min(1f, hudEnterAlpha + dt / 0.36f);
        stepHudAnimations(snap, vx, vy, dt);
    }

    private void stepLobbyAnimations(TableSnapshot snap, float vx, float vy, float dt) {
        List<LobbySeat> curSeats = buildLobbySeats(snap);
        closingLobby = curSeats;
        int occupiedCount = 0;
        for (int i = 0; i < Math.min(4, curSeats.size()); i++) {
            LobbySeat cur = curSeats.get(i);
            if (cur.occupied()) occupiedCount++;
            LobbySeat prev = lastLobbySeats[i];
            if (prev != null
                    && (prev.occupied() != cur.occupied()
                            || prev.isAi() != cur.isAi()
                            || !prev.name().equals(cur.name()))) {
                prevLobbySeats[i] = prev;
                lobbySeatPopT[i] = 0f;
            }
            lastLobbySeats[i] = cur;
            lobbySeatPopT[i] = Math.min(1f, lobbySeatPopT[i] + dt / 0.26f);
        }

        float fx = toFolioLocalX(vx);
        float fy = toFolioLocalY(vy);
        boolean isHost = (snap.viewerSeat() == snap.hostSeat());
        boolean canStart = isHost && occupiedCount >= 2;

        boolean hovClose =
                Math.hypot(
                                fx - StarlampFolioRenderer.folioCloseCenterX(0f),
                                fy - StarlampFolioRenderer.folioCloseCenterY(0f))
                        <= StarlampFolioRenderer.folioCloseRadius() + 2f;
        boolean hovLeave = inRect(fx, fy, StarlampFolioRenderer.lobbyLeaveRect());
        boolean hovStart = canStart && inRect(fx, fy, StarlampFolioRenderer.lobbyStartRect());

        lobbyCloseHover = moveTowardSmooth(lobbyCloseHover, hovClose ? 1f : 0f, 15f, dt);
        lobbyLeaveHover = moveTowardSmooth(lobbyLeaveHover, hovLeave ? 1f : 0f, 15f, dt);
        lobbyStartHover = moveTowardSmooth(lobbyStartHover, hovStart ? 1f : 0f, 15f, dt);

        for (int i = 0; i < Math.min(4, curSeats.size()); i++) {
            LobbySeat s = curSeats.get(i);
            boolean hovSeatBtn = false;
            if (isHost) {
                if (s.occupied() && s.isAi()) {
                    hovSeatBtn = inRect(fx, fy, StarlampFolioRenderer.lobbyRemoveAiRect(0f, 0f, i));
                } else if (!s.occupied()) {
                    hovSeatBtn = inRect(fx, fy, StarlampFolioRenderer.lobbyAddAiRect(0f, 0f, i));
                }
            }
            lobbySeatBtnHover[i] =
                    moveTowardSmooth(lobbySeatBtnHover[i], hovSeatBtn ? 1f : 0f, 15f, dt);
        }
    }

    private void stepResultAnimations(TableSnapshot snap, float vx, float vy, float dt) {
        float fx = toFolioLocalX(vx);
        float fy = toFolioLocalY(vy);
        boolean isHost = (snap.viewerSeat() == snap.hostSeat());
        boolean hovClose =
                Math.hypot(
                                fx - StarlampFolioRenderer.folioCloseCenterX(0f),
                                fy - StarlampFolioRenderer.folioCloseCenterY(0f))
                        <= StarlampFolioRenderer.folioCloseRadius() + 2f;
        boolean hovLeave = inRect(fx, fy, StarlampFolioRenderer.resultLeaveRect());
        boolean hovRematch = isHost && inRect(fx, fy, StarlampFolioRenderer.resultAgainRect());
        resultCloseHover = moveTowardSmooth(resultCloseHover, hovClose ? 1f : 0f, 15f, dt);
        resultLeaveHover = moveTowardSmooth(resultLeaveHover, hovLeave ? 1f : 0f, 15f, dt);
        resultRematchHover = moveTowardSmooth(resultRematchHover, hovRematch ? 1f : 0f, 15f, dt);
    }

    private void stepHudAnimations(TableSnapshot snap, float vx, float vy, float dt) {
        frameSeats = buildDynamicCompassSeats(snap);
        List<CompassSeat> seats = frameSeats;
        int k = Math.max(1, seats.size());

        // 1. Compass active ring glide, active plaque swap, suit color blend, direction reversal
        int activeSlot = -1;
        CompassSeat activeSeatObj = null;
        for (int i = 0; i < seats.size(); i++) {
            boolean isAct = seats.get(i).activeTurn();
            seatActiveT[i] =
                    moveTowardSmooth(
                            seatActiveT[i],
                            isAct && (opening < 0 || opening > 1.55f || reduced) ? 1f : 0f,
                            11f,
                            dt);
            if (isAct) {
                activeSlot = i;
                activeSeatObj = seats.get(i);
            }
        }
        if (activeSlot >= 0) {
            float targetAng = StarlampOverlayRenderer.seatCompassAngleDeg(activeSlot, k);
            if (opening >= 0 && !reduced) {
                float p = StarlampMotionArt.range(opening, .14f, 1.76f);
                compassRingAngleDeg = targetAng - 585 * (1 - StarlampMotionArt.smooth(p, 0, 1));
                hasCompassRingAngle = true;
            } else if (!hasCompassRingAngle) {
                compassRingAngleDeg = targetAng;
                hasCompassRingAngle = true;
            } else {
                float delta = wrapAngle180(targetAng - compassRingAngleDeg);
                compassRingAngleDeg += delta * dampFactor(11.5f, dt);
            }
        }

        if (activeSeatObj != null && activeSeatObj.worldSeatIndex() != lastActiveWorldSeat) {
            if (lastActiveWorldSeat >= 0) {
                for (CompassSeat cs : seats) {
                    if (cs.worldSeatIndex() == lastActiveWorldSeat) {
                        prevActivePlaqueSeat = cs;
                        break;
                    }
                }
                plaqueSwapT = 0f;
            }
            lastActiveWorldSeat = activeSeatObj.worldSeatIndex();
        }
        plaqueSwapT = Math.min(1f, plaqueSwapT + dt / 0.24f);

        int targetSuitCol =
                (snap.activeColor() == null || snap.activeColor() == CardColor.WILD)
                        ? StarlampOverlayRenderer.DIAMOND_ICE
                        : snap.activeColor().primary;
        if (!suitColorInit) {
            blendedSuitColor = targetSuitCol;
            suitColorInit = true;
        } else {
            blendedSuitColor =
                    StarlampDraw.lerpColor(blendedSuitColor, targetSuitCol, dampFactor(9.5f, dt));
        }

        float targetDir = snap.counterClockwise() ? -1f : 1f;
        if (!dirBlendInit) {
            dirBlend = targetDir;
            dirBlendInit = true;
        } else {
            dirBlend = moveTowardSmooth(dirBlend, targetDir, 9.0f, dt);
        }

        if (snap.pendingDrawStack() != lastPendingStack || snap.starTideActive() != lastStarTide) {
            if (snap.pendingDrawStack() > 0 || snap.starTideActive()) {
                centerBadgeScale = 1.28f;
            }
            lastPendingStack = snap.pendingDrawStack();
            lastStarTide = snap.starTideActive();
        }
        centerBadgeScale = moveTowardSmooth(centerBadgeScale, 1.0f, 10.5f, dt);

        // 2. Speech bubble fade-in / fade-out tracking
        for (int i = 0; i < seats.size(); i++) {
            CompassSeat cs = seats.get(i);
            BubbleTrack track =
                    speechBubbles.computeIfAbsent(cs.worldSeatIndex(), id -> new BubbleTrack());
            boolean hasText = cs.bubbleText() != null && !cs.bubbleText().isEmpty();
            if (hasText) {
                if (!cs.bubbleText().equals(track.text)) {
                    track.text = cs.bubbleText();
                    track.slideY = 8f;
                }
                track.active = true;
                track.alpha = moveTowardSmooth(track.alpha, 1f, 12f, dt);
                track.slideY = moveTowardSmooth(track.slideY, 0f, 12f, dt);
            } else {
                track.active = false;
                track.alpha = moveTowardSmooth(track.alpha, 0f, 9f, dt);
                track.slideY = moveTowardSmooth(track.slideY, -6f, 9f, dt);
            }
        }

        // 3. Bottom-left quick-bubble seal button, drawer slide & gliding indicator
        boolean hovBubbleBtn = inRect(vx, vy, 28f, VIRTUAL_H - 72f, 42f, 42f);
        bubbleBtnHover = moveTowardSmooth(bubbleBtnHover, hovBubbleBtn ? 1f : 0f, 15f, dt);
        bubbleMenuOpenT =
                moveTowardSmooth(
                        bubbleMenuOpenT, bubbleMenuOpen ? 1f : 0f, bubbleMenuOpen ? 16f : 18f, dt);
        hoveredBubbleIndex = bubbleMenuOpen ? hitTestBubbleMenuRow(vx, vy) : -1;
        if (hoveredBubbleIndex >= 0) {
            if (bubbleGlideAlpha < 0.05f) {
                bubbleGlideRow = hoveredBubbleIndex;
            } else {
                bubbleGlideRow = moveTowardSmooth(bubbleGlideRow, hoveredBubbleIndex, 20f, dt);
            }
            bubbleGlideAlpha = moveTowardSmooth(bubbleGlideAlpha, 1f, 18f, dt);
        } else {
            bubbleGlideAlpha = moveTowardSmooth(bubbleGlideAlpha, 0f, 16f, dt);
        }

        // 4. Modals: Color wheel, Brass wheel, StarTide dial
        boolean choosingColor =
                snap.phase() == MatchPhase.CHOOSING_COLOR && snap.activeSeat() == snap.viewerSeat();
        if (choosingColor) dial.countHand(snap.ownHand());
        colorWheelOpenT =
                reduced
                        ? (choosingColor ? 1 : 0)
                        : choosingColor
                                ? Math.min(1f, colorWheelOpenT + dt / 0.24f)
                                : moveTowardSmooth(colorWheelOpenT, 0f, 14f, dt);
        hoveredColorSector =
                choosingColor ? hitTestColorWheel(vx, vy, virtualW * 0.5f, VIRTUAL_H * 0.43f) : -1;
        for (int i = 0; i < 4; i++) {
            float target = (choosingColor && i == hoveredColorSector) ? 1f : 0f;
            colorSectorHoverT[i] = moveTowardSmooth(colorSectorHoverT[i], target, 14f, dt);
        }
        if (snap.phase() == MatchPhase.WHEEL_SPIN) {
            wheelJudgeOpenT = Math.min(1f, wheelJudgeOpenT + dt / 0.30f);
        } else {
            wheelJudgeOpenT = Math.max(0f, wheelJudgeOpenT - dt / 0.24f);
        }
        if (snap.phase() == MatchPhase.STARTIDE_SPIN) {
            starTideOpenT = Math.min(1f, starTideOpenT + dt / 0.30f);
        } else {
            starTideOpenT = Math.max(0f, starTideOpenT - dt / 0.24f);
        }

        if (reduced) {
            wheelJudgeOpenT = snap.phase() == MatchPhase.WHEEL_SPIN ? 1 : 0;
            starTideOpenT = snap.phase() == MatchPhase.STARTIDE_SPIN ? 1 : 0;
        }

        // Spatial active-opponent transparent tabletop tag smoothing
        int actSeat = snap.activeSeat();
        int relOff =
                (actSeat >= 0 && snap.viewerSeat() >= 0)
                        ? Math.floorMod(actSeat - snap.viewerSeat(), 4)
                        : 0;
        boolean showOpponentTag =
                relOff >= 1
                        && relOff <= 3
                        && actSeat < snap.seats().size()
                        && snap.seats().get(actSeat).occupied();
        if (showOpponentTag
                && (opening < 0 || (!reduced && opening >= 2.7f))
                && (relOff != 2 || (starTideOpenT < .01f && wheelJudgeOpenT < .01f))) {
            if (relOff != spatialTagRelOffset) {
                spatialTagAlpha = 0f;
                spatialTagRelOffset = relOff;
            }
            PublicSeat os = snap.seats().get(actSeat);
            spatialTagName = os.name();
            spatialTagCards = os.cardCount();
            spatialTagAlpha = moveTowardSmooth(spatialTagAlpha, 1f, 11f, dt);
        } else {
            spatialTagAlpha = moveTowardSmooth(spatialTagAlpha, 0f, 13f, dt);
        }

        // Floating interactive confirm button (PRE_DRAW / PRE_WHEEL / PRE_STARTIDE for local
        // viewer)
        boolean showConfirm = isLocalConfirmBufferActive(snap);
        if (showConfirm) {
            confirmBtnOpenT = Math.min(1f, confirmBtnOpenT + dt / 0.24f);
            lastConfirmBtnLabel = confirmButtonLabel(snap);
            lastConfirmBtnAccent = confirmButtonAccent(snap);
            lastConfirmRingProgress = computeBufferRingProgress(snap);
            boolean hovConfirm =
                    inRect(
                            vx,
                            vy,
                            StarlampOverlayRenderer.floatingConfirmButtonRect(virtualW, VIRTUAL_H));
            confirmBtnHoverT = moveTowardSmooth(confirmBtnHoverT, hovConfirm ? 1f : 0f, 15f, dt);
        } else {
            confirmBtnOpenT = Math.max(0f, confirmBtnOpenT - dt / 0.18f);
            confirmBtnHoverT = moveTowardSmooth(confirmBtnHoverT, 0f, 15f, dt);
        }

        // 5. Hand synchronization, hover spring, drag physics & flying card arcs
        if (!sameCardSequence(lastSyncedHand, snap.ownHand())) {
            syncHandVisuals(snap.ownHand(), false);
        }

        if (dragIndex >= 0) {
            // Re-validate dragIndex if hand changed mid-drag
            if (dragIndex >= handAnims.size()
                    || (dragCard != null && !dragCard.equals(handAnims.get(dragIndex).card))) {
                int relocated = findCardIndex(handAnims, dragCard);
                if (relocated >= 0) {
                    dragIndex = relocated;
                } else {
                    cancelDrag();
                }
            }
        }

        if ((opening < 0 || opening > 2.2f)
                && dragIndex < 0
                && !input.pending()
                && !choosingColor
                && !bubbleMenuOpen
                && !hovBubbleBtn) {
            hoveredCardIndex = hoverSlot(vx, vy);
            if (hoveredCardIndex < 0) fan.reset();
        } else {
            hoveredCardIndex = -1;
        }

        stepHandPhysics(snap, vx, vy, dt);
        stepFlyingCards(dt);
    }

    private void stepHandPhysics(TableSnapshot snap, float vx, float vy, float dt) {
        int n = handAnims.size();
        if (dragIndex >= 0
                && !dragActive
                && Math.hypot(vx - dragPressVx, vy - dragPressVy) >= DRAG_ACTIVATE_DIST) {
            dragActive = true;
        }
        boolean hidingDraggedFromFan = (dragIndex >= 0 && dragActive);
        int visibleFanCount = 0;
        for (int i = 0; i < n; i++) {
            if (hidingDraggedFromFan && i == dragIndex) continue;
            if (i == input.hidden()) continue;
            visibleFanCount++;
        }

        float cardH = 148f;
        float baseY = VIRTUAL_H - cardH - 34f;

        // Compute fan slot index of hovered card (for smooth neighbor spread!)
        int hoveredFanSlot = -1;
        if (hoveredCardIndex >= 0 && !hidingDraggedFromFan) {
            int slotCursor = 0;
            for (int i = 0; i < n; i++) {
                if (i == input.hidden()) continue;
                if (i == hoveredCardIndex) {
                    hoveredFanSlot = slotCursor;
                    break;
                }
                slotCursor++;
            }
        }

        int fanSlot = 0;
        for (int i = 0; i < n; i++) {
            HandCardAnim hc = handAnims.get(i);
            if (i == input.hidden()) {
                hc.alpha = 0f;
                continue;
            }

            if (opening >= 0) hc.dealDelay = 0;
            hc.flip = 1;
            if (hc.dealDelay > 0f) {
                hc.dealDelay = Math.max(0f, hc.dealDelay - dt);
                fanSlot++;
                continue;
            }
            if (hc.shakeTime > 0f) {
                hc.shakeTime = Math.max(0f, hc.shakeTime - dt);
            }

            if (i == dragIndex && dragActive) {
                // Smoothly collapse grab offset so the card centers naturally beneath cursor
                dragGrabOffsetX = moveTowardSmooth(dragGrabOffsetX, 0f, 18f, dt);
                dragGrabOffsetY = moveTowardSmooth(dragGrabOffsetY, -8f, 18f, dt);
                float nextX = vx + dragGrabOffsetX;
                float nextY = vy + dragGrabOffsetY;
                float instVelX = (nextX - dragPosX) / Math.max(0.004f, dt);
                dragVelX = moveTowardSmooth(dragVelX, instVelX, 14f, dt);
                dragPosX = nextX;
                dragPosY = nextY;
                float targetTilt = reduced ? 0 : Mth.clamp(dragVelX * 0.015f, -18f, 18f);
                dragAngleDeg = moveTowardSmooth(dragAngleDeg, targetTilt, 16f, dt);

                // A small visual pull on a legal throw. Hit testing always uses the raw gesture.
                float pull = reduced ? 0 : hc.playReady * hc.playReady;
                hc.x = dragPosX + Mth.clamp(virtualW * .5f - dragPosX, -90, 90) * .15f * pull;
                hc.y = dragPosY - 9f * pull;
                hc.wave = 0;
                hc.angleDeg = dragAngleDeg;
                hc.scale = moveTowardSmooth(hc.scale, 1.10f, 18f, dt);
                hc.alpha = moveTowardSmooth(hc.alpha, 1f, 20f, dt);
                hc.hoverT = moveTowardSmooth(hc.hoverT, 1f, 18f, dt);

                boolean pastThreshold = reachedTable(vy);
                boolean canPlay = canPlayCardNow(snap, dragIndex);
                hc.playReady =
                        moveTowardSmooth(
                                hc.playReady, (pastThreshold && canPlay) ? 1f : 0f, 14f, dt);
                continue;
            }

            // Damping stays live while the legal cards light up from the centre outwards.
            float norm =
                    (visibleFanCount <= 1)
                            ? 0f
                            : ((fanSlot / (float) (visibleFanCount - 1)) * 2f - 1f);
            float baseAngle = norm * 9.5f;
            float arcDrop = norm * norm * 18f;
            boolean hovered = (i == hoveredCardIndex && !hidingDraggedFromFan);
            boolean pressedBeforeMove = (i == dragIndex && !dragActive);

            float spreadX = 0f;
            if (hoveredFanSlot >= 0 && fanSlot != hoveredFanSlot) {
                int diff = fanSlot - hoveredFanSlot;
                float mag = Math.max(0f, 26f - (Math.abs(diff) - 1) * 9f);
                spreadX = diff < 0 ? -mag : mag;
            }

            hc.hoverT =
                    moveTowardSmooth(hc.hoverT, (hovered || pressedBeforeMove) ? 1f : 0f, 16f, dt);
            hc.playReady = moveTowardSmooth(hc.playReady, 0f, 14f, dt);

            boolean legal = lamp.active() && !input.pending() && canPlayCardNow(snap, i);
            hc.playable = moveTowardSmooth(hc.playable, legal ? 1 : 0, 20, dt);
            hc.wave = legal ? lamp.fanWave(Math.abs(norm), reduced) : 0;
            float liftY = -(reduced ? 14f : 30f) * hc.hoverT - 7f * hc.playable - 12f * hc.wave;
            if (reduced) hc.shakeTime = 0;
            float shakeOffsetX = 0f;
            if (hc.shakeTime > 0f) {
                float p = hc.shakeTime / 0.34f;
                shakeOffsetX = (float) Math.sin((1f - p) * Math.PI * 5.0) * 10.5f * p;
            }

            float targetX = fan.center(virtualW, visibleFanCount, fanSlot) + spreadX + shakeOffsetX;
            float targetY = baseY + arcDrop + liftY + cardH * 0.5f;
            float targetAngle = baseAngle * (1f - 0.78f * hc.hoverT);
            float targetScale = 1.0f + 0.14f * hc.hoverT;

            if (opening >= 0 && !reduced && opening < 2.25f) {
                float t = StarlampDeal.card(opening, i);
                float e = StarlampMotionArt.smooth(t, 0, 1);
                float arc = 4 * t * (1 - t);
                float originX = projection.trayX(virtualW);
                float originY = projection.trayY(VIRTUAL_H);
                float far = 1 - StarlampMotionArt.smooth(originY, 265, 430);
                float swing = originX < virtualW * .5f ? -1 : 1;
                float travel = StarlampMotionArt.smooth(t, far * .23f, 1);
                hc.x =
                        StarlampMotionArt.mix(originX, targetX, travel)
                                + arc * (norm * 24 + swing * far * 91);
                hc.y =
                        StarlampMotionArt.mix(originY, targetY, e)
                                - arc * (56 + 13 * norm - 53 * far);
                hc.scale = StarlampMotionArt.mix(.38f, targetScale, e) + .115f * arc;
                hc.angleDeg = StarlampMotionArt.mix(20, targetAngle, e) - arc * (13 + norm * 18);
                hc.alpha = StarlampMotionArt.smooth(t, 0, .17f);
                hc.flip = -(float) Math.cos(Math.PI * StarlampMotionArt.smooth(t, .21f, .8f));
                hc.newlyDealt = t < 1;
                fanSlot++;
                continue;
            }
            float speed = hc.newlyDealt ? 11.5f : fan.pinned() ? 24f : 17f;
            hc.x = moveTowardSmooth(hc.x, targetX, speed, dt);
            hc.y = moveTowardSmooth(hc.y, targetY, speed, dt);
            hc.angleDeg = moveTowardSmooth(hc.angleDeg, targetAngle, speed, dt);
            hc.scale = moveTowardSmooth(hc.scale, targetScale, speed, dt);
            hc.alpha = moveTowardSmooth(hc.alpha, 1f, 14f, dt);
            if (hc.newlyDealt && Math.hypot(hc.x - targetX, hc.y - targetY) < 4f) {
                hc.newlyDealt = false;
            }

            fanSlot++;
        }

        // Play-release zone & soft rejection hint feedback
        boolean pastThresh = dragIndex >= 0 && dragActive && reachedTable(vy);
        boolean playableDrag = pastThresh && canPlayCardNow(snap, dragIndex);
        boolean unplayableDrag = pastThresh && !playableDrag;

        playZoneGlow = moveTowardSmooth(playZoneGlow, playableDrag ? 1f : 0f, 13f, dt);
        if (unplayableDrag) {
            rejectHintText =
                    (snap.phase() != MatchPhase.PLAYING_TURN
                                    || snap.activeSeat() != snap.viewerSeat())
                            ? "等待你的回合"
                            : snap.pendingDrawStack() > 0 ? "只能续叠 +2" : "当前不可出该牌";
        }
        rejectHintAlpha = moveTowardSmooth(rejectHintAlpha, unplayableDrag ? 1f : 0f, 13f, dt);
    }

    private void stepFlyingCards(float dt) {
        Iterator<FlyingCardAnim> it = flyingCards.iterator();
        while (it.hasNext()) {
            FlyingCardAnim fc = it.next();
            fc.elapsed += dt;
            if (fc.elapsed >= fc.duration) {
                it.remove();
            }
        }
    }

    // Cards leave the tray in sequence. Even a large stack has a short bounded
    // stagger, so rasterization and upload do not all land on a single frame.
    private float dealInterval(int count) {
        return Math.min(reduced ? .012f : .035f, (reduced ? .18f : .39f) / Math.max(1, count - 1));
    }

    private void syncHandVisuals(List<StarlampCard> newHand, boolean openingDeal) {
        fan.reset();
        hoveredCardIndex = -1;
        lastSyncedHand = List.copyOf(newHand);
        if (openingDeal || handAnims.isEmpty()) {
            handAnims.clear();
            int n = newHand.size();
            for (int i = 0; i < n; i++) {
                float delay = opening < 0 ? i * dealInterval(n) : 0f;
                handAnims.add(
                        new HandCardAnim(
                                newHand.get(i),
                                virtualW * .5f
                                        + (i - (n - 1) * .5f)
                                                * Math.min(76f, virtualW * .54f / Math.max(1, n)),
                                VIRTUAL_H - (reduced ? 108 : 36),
                                12f,
                                0.78f,
                                0f,
                                delay,
                                true));
            }
            return;
        }

        // Preserve visual continuity when sorting/drawing/playing cards
        boolean[] used = new boolean[handAnims.size()];
        if (acceptedIndex >= 0 && acceptedIndex < used.length) used[acceptedIndex] = true;
        List<HandCardAnim> matched = new ArrayList<>(newHand.size());

        // First pass: if dragging, keep exact dragged visual bound to matching card
        int draggedNewSlot = -1;
        if (dragIndex >= 0 && dragIndex < handAnims.size()) {
            HandCardAnim draggedAnim = handAnims.get(dragIndex);
            for (int j = 0; j < newHand.size(); j++) {
                if (newHand.get(j).equals(draggedAnim.card)) {
                    draggedNewSlot = j;
                    break;
                }
            }
        }

        int entrants = 0;
        float interval = dealInterval(Math.max(1, newHand.size() - handAnims.size()));
        for (int j = 0; j < newHand.size(); j++) {
            StarlampCard target = newHand.get(j);
            if (j == draggedNewSlot && dragIndex >= 0 && dragIndex < handAnims.size()) {
                used[dragIndex] = true;
                matched.add(handAnims.get(dragIndex));
                continue;
            }
            int bestOld = -1;
            int bestDist = Integer.MAX_VALUE;
            for (int i = 0; i < handAnims.size(); i++) {
                if (used[i]) continue;
                if (i == dragIndex && draggedNewSlot >= 0) continue;
                if (handAnims.get(i).card.equals(target)) {
                    int dist = Math.abs(i - j);
                    if (dist < bestDist) {
                        bestDist = dist;
                        bestOld = i;
                    }
                }
            }
            if (bestOld >= 0) {
                used[bestOld] = true;
                HandCardAnim reused = handAnims.get(bestOld);
                reused.card = target;
                matched.add(reused);
            } else {
                // A draw starts at the projected tray, which moves with the player's seat.
                matched.add(
                        new HandCardAnim(
                                target,
                                reduced
                                        ? fan.center(virtualW, newHand.size(), j)
                                        : projection.trayX(virtualW),
                                reduced ? VIRTUAL_H - 108 : projection.trayY(VIRTUAL_H),
                                16f,
                                reduced ? 1f : .72f,
                                0f,
                                entrants++ * interval,
                                true));
            }
        }

        handAnims.clear();
        handAnims.addAll(matched);
        if (dragIndex >= 0) {
            dragIndex = draggedNewSlot;
            if (dragIndex < 0) {
                cancelDrag();
            }
        }
    }

    private void paintFrame(Canvas c, StarlampDraw d, StarlampGlass glass, TableSnapshot snap) {
        if (opening < 0 || opening >= .38f || closingLobbyState == null) d.dropFoldingPage();
        MatchPhase phase = snap.phase();
        if (phase == MatchPhase.LOBBY) {
            StarlampFolioRenderer.renderModalBackdrop(c, glass, virtualW, VIRTUAL_H, scrimAlpha);
            float fScale = computeFolioScale();
            c.save();
            c.translate(virtualW * 0.5f, VIRTUAL_H * 0.5f);
            c.scale(fScale, fScale);
            c.translate(-FOLIO_W * 0.5f, -FOLIO_H * 0.5f);
            LobbyAnimState lobbyAnim =
                    new LobbyAnimState(
                            snap.viewerSeat() == snap.hostSeat(),
                            modalEnterT,
                            lobbyCloseHover,
                            lobbyLeaveHover,
                            lobbyStartHover,
                            lobbySeatBtnHover.clone(),
                            lobbySeatPopT.clone(),
                            prevLobbySeats.clone(),
                            clockSec);
            closingLobbyState = lobbyAnim;
            StarlampFolioRenderer.renderLobbyFolio(c, d, glass, 0f, 0f, closingLobby, lobbyAnim);
            c.restore();
            return;
        }

        if (phase == MatchPhase.FINISHED) {
            float departing = 1 - StarlampMotionArt.smooth(resultElapsed, 0, .37f);
            if (departing > .01f && !handAnims.isEmpty()) {
                HudAnimState prev = buildHudAnimState(snap, buildHudState(snap));
                int layer =
                        StarlampDraw.saveLayerAlpha(
                                c,
                                io.github.humbleui.types.Rect.makeWH(virtualW, VIRTUAL_H),
                                departing);
                StarlampOverlayRenderer.drawAnimatedFanHand(
                        c, d, prev.renderedHand(), prev.flyingCards());
                c.restoreToCount(layer);
            }
            if (resultElapsed > .34f)
                StarlampFolioRenderer.renderModalBackdrop(
                        c,
                        glass,
                        virtualW,
                        VIRTUAL_H,
                        StarlampMotionArt.smooth(resultElapsed, .34f, 1.02f));
            StarlampCard winCard =
                    snap.winningCard() != null
                            ? snap.winningCard()
                            : (snap.topDiscard() != null
                                    ? snap.topDiscard()
                                    : StarlampCard.number(CardColor.FROST, 7));
            List<ResultEntry> entries = buildResultEntries(snap);
            float winnerT = staggerProgress(resultElapsed, 1.39f, .27f);
            float[] rowT = new float[4];
            for (int i = 0; i < 4; i++)
                rowT[i] = staggerProgress(resultElapsed, 1.08f + i * .105f, .38f);
            float stripT = staggerProgress(resultElapsed, 1.65f, .37f);

            ResultAnimState resAnim =
                    new ResultAnimState(
                            modalEnterT,
                            winnerT,
                            rowT,
                            stripT,
                            resultCloseHover,
                            resultLeaveHover,
                            resultRematchHover);

            float fScale = computeFolioScale();
            boolean isHost = (snap.viewerSeat() == snap.hostSeat());
            if (modalEnterT > .001f) {
                c.save();
                c.translate(virtualW * 0.5f, VIRTUAL_H * 0.5f);
                c.scale(fScale, fScale);
                c.translate(-FOLIO_W * 0.5f, -FOLIO_H * 0.5f);
                StarlampFolioRenderer.renderResultFolio(
                        c,
                        d,
                        glass,
                        0f,
                        0f,
                        entries,
                        winCard,
                        Math.max(1, snap.totalRounds()),
                        durationLabel,
                        resAnim,
                        isHost);
                c.restore();
            }
            if (!entries.isEmpty())
                StarlampFinale.render(
                        c, d, virtualW, VIRTUAL_H, fScale, resultElapsed, winCard, entries.get(0));
            return;
        }

        // Active Match: 100% bright, unblurred, undimmed first-person tabletop + HUB frosted HUD!
        HudState hud = buildHudState(snap);
        HudAnimState hudAnim = buildHudAnimState(snap, hud);
        if (opening >= 0 && closingLobbyState != null && opening < .38f) {
            float k = StarlampMotionArt.smooth(opening, 0, .38f);
            StarlampFolioRenderer.renderModalBackdrop(c, glass, virtualW, VIRTUAL_H, 1 - k);
            c.save();
            d.foldLobby(
                    c,
                    virtualW,
                    VIRTUAL_H,
                    k,
                    paper -> {
                        paper.translate(virtualW * .5f, VIRTUAL_H * .5f);
                        float sc = computeFolioScale();
                        paper.scale(sc, sc);
                        paper.translate(-FOLIO_W * .5f, -FOLIO_H * .5f);
                        StarlampFolioRenderer.renderLobbyFolio(
                                paper, d, glass, 0, 0, closingLobby, closingLobbyState);
                    });
            c.restore();
        }
        if (opening < 0 || opening >= .07f || reduced) d.primeHand(snap.ownHand());
        landing.draw(c, d, projection.pileX(virtualW), projection.pileY(VIRTUAL_H));
        StarlampOverlayRenderer.renderInGameHud(
                c, d, glass, virtualW, VIRTUAL_H, hud, hudAnim, reduced ? -1 : opening);

        StarlampMotionArt.turn(
                c,
                d,
                virtualW,
                VIRTUAL_H,
                lamp,
                snap.activeColor(),
                reduced,
                lampOpacity,
                projection);
        if (hoveredCardIndex >= 0
                && hoveredCardIndex < handAnims.size()
                && StarlampFan.crowded(virtualW, handAnims.size())
                && dragIndex < 0) {
            HandCardAnim selected = handAnims.get(hoveredCardIndex);
            StarlampMotionArt.fanCaption(
                    c,
                    d,
                    virtualW,
                    VIRTUAL_H,
                    selected.card,
                    fan.index(hoveredCardIndex, handAnims.size()),
                    selected.hoverT);
        }
        // Transparent active-opponent tabletop tag in the 3 seat zones (Left / Top / Right)
        boolean inBuffer = (phase == MatchPhase.ACTION_BUFFER);
        float bufferProgress = inBuffer ? computeBufferRingProgress(snap) : 0f;
        if (opening >= 0
                && reduced
                && snap.activeSeat() >= 0
                && snap.activeSeat() < snap.seats().size()) {
            String first =
                    snap.activeSeat() == snap.viewerSeat()
                            ? "你"
                            : snap.seats().get(snap.activeSeat()).name();
            StarlampOverlayRenderer.renderSelfCountdownBadge(
                    c,
                    d,
                    glass,
                    virtualW,
                    VIRTUAL_H,
                    bufferProgress,
                    "先手 · " + first,
                    StarlampOverlayRenderer.GOLD_BRIGHT);
        } else if (spatialTagAlpha > 0.01f
                && spatialTagRelOffset >= 1
                && spatialTagRelOffset <= 3) {
            StarlampOverlayRenderer.renderSpatialActivePlayerTag(
                    c,
                    d,
                    virtualW,
                    VIRTUAL_H,
                    spatialTagRelOffset,
                    spatialTagName,
                    spatialTagCards,
                    spatialTagAlpha * hudEnterAlpha,
                    inBuffer,
                    bufferProgress);
        } else if (inBuffer
                && !dial.delivering()
                && snap.activeSeat() == snap.viewerSeat()
                && (snap.bufferKind() == BufferKind.SKIPPED_HOLD
                        || snap.bufferKind() == BufferKind.POST_DRAW_HOLD)) {
            // Local player's own countdown ring right above the center of their fan hand!
            String cap =
                    switch (snap.bufferKind()) {
                        case SKIPPED_HOLD ->
                                snap.topDiscard() != null
                                                && snap.topDiscard().kind()
                                                        == StarlampCard.CardKind.WILD_WHEEL
                                        ? "转盘 +0 · 跳过"
                                        : "本轮跳过";
                        case POST_DRAW_HOLD -> "已补牌 · 本轮跳过";
                        default -> "";
                    };
            int accent =
                    (snap.bufferKind() == BufferKind.SKIPPED_HOLD)
                            ? StarlampDraw.ACCENT_CORAL
                            : StarlampOverlayRenderer.GOLD_BRIGHT;
            StarlampOverlayRenderer.renderSelfCountdownBadge(
                    c, d, glass, virtualW, VIRTUAL_H, bufferProgress, cap, accent);
        }

        // Floating interactive confirm pill above hand for PRE_DRAW / PRE_WHEEL / PRE_STARTIDE
        if (confirmBtnOpenT > 0.01f
                && phase != MatchPhase.WHEEL_SPIN
                && phase != MatchPhase.STARTIDE_SPIN) {
            StarlampOverlayRenderer.renderFloatingActionConfirmButton(
                    c,
                    d,
                    glass,
                    virtualW,
                    VIRTUAL_H,
                    input.pending() && isLocalConfirmBufferActive(snap)
                            ? "已确认"
                            : lastConfirmBtnLabel,
                    lastConfirmBtnAccent,
                    isLocalConfirmBufferActive(snap) ? bufferProgress : lastConfirmRingProgress,
                    confirmBtnOpenT,
                    confirmBtnHoverT);
        }

        float dialCx = virtualW * 0.5f;
        float dialCy = VIRTUAL_H * 0.43f;

        // Frameless Color Picker (elastic open, smooth sector pop-out, burst starburst ring)
        long flashAge = System.currentTimeMillis() - colorPickFlashStartMs;
        float pickFlash =
                (!reduced && flashAge >= 0 && flashAge < 320 && colorPickFlashSector >= 0)
                        ? (1.0f - (flashAge / 320.0f))
                        : 0f;
        if (colorWheelOpenT > 0.01f || pickFlash > 0.01f) {
            StarlampOverlayRenderer.renderColorPickerCard(
                    c,
                    d,
                    glass,
                    dialCx,
                    dialCy,
                    colorWheelOpenT,
                    colorSectorHoverT,
                    pickFlash > 0f ? colorPickFlashSector : -1,
                    pickFlash,
                    dial.labels());
            if (colorWheelOpenT > .02f) {
                String cap = input.pending() ? "已选定花色" : "选择下一轮花色";
                StarlampDial.plate(
                        c,
                        d,
                        dialCx,
                        dialCy + 166,
                        cap,
                        StarlampOverlayRenderer.GOLD_BRIGHT,
                        StarlampMotionArt.smooth(colorWheelOpenT, .12f, .83f),
                        1);
            }
        }

        if (wheelJudgeOpenT > 0.01f) {
            StarlampOverlayRenderer.renderWheelJudgeCard(
                    c, d, glass, dialCx, dialCy, dial.angle(), wheelJudgeOpenT, dial.pawl());
        }
        if (starTideOpenT > 0.01f) {
            StarlampOverlayRenderer.renderStarTideJudgeCard(
                    c, d, glass, dialCx, dialCy, dial.angle(), starTideOpenT);
        }
        dial.render(c, d, virtualW, VIRTUAL_H, reduced);

        // Top-right slide-in HUB frosted-glass state transition toast cards
        if (!activeToasts.isEmpty()) {
            StarlampOverlayRenderer.renderStateToasts(
                    c, d, glass, virtualW, buildToastRenderStates());
        }
    }

    private void stepStateToasts(TableSnapshot snap, float dt) {
        MatchPhase phase = snap.phase();
        if (phase == MatchPhase.LOBBY || phase == MatchPhase.FINISHED) {
            activeToasts.clear();
            lastSeenToastSeq = snap.lastToastSeq();
            return;
        }

        if (lastSeenToastSeq < 0) {
            lastSeenToastSeq = snap.lastToastSeq();
        }

        if (snap.lastToastSeq() > lastSeenToastSeq
                && snap.lastToastKind() != StarlampMatchEngine.TOAST_NONE
                && snap.lastToastTitle() != null
                && !snap.lastToastTitle().isEmpty()) {
            lastSeenToastSeq = snap.lastToastSeq();
            pushToast(
                    snap.lastToastKind(),
                    snap.lastToastAccent(),
                    snap.lastToastTitle(),
                    snap.lastToastDetail());
        }
        // A persistent lamp beside the fan replaces the short top-right turn toast.

        float inDur = 0.24f;
        float outDur = 0.24f;
        float smoothY = dampFactor(14.0f, dt);
        for (int i = activeToasts.size() - 1; i >= 0; i--) {
            LiveToast t = activeToasts.get(i);
            t.age += dt;
            if (t.age >= inDur + t.holdDuration + outDur) {
                activeToasts.remove(i);
            }
        }
        for (int i = 0; i < activeToasts.size(); i++) {
            float targetY = i * 64f;
            LiveToast t = activeToasts.get(i);
            t.yOffset += (targetY - t.yOffset) * smoothY;
        }
    }

    private void pushToast(int kind, int accentArgb, String title, String detail) {
        if (activeToasts.size() >= 2) {
            activeToasts.remove(activeToasts.size() - 1);
        }
        activeToasts.add(0, new LiveToast(kind, accentArgb, title, detail, 0f));
    }

    private List<ToastCardState> buildToastRenderStates() {
        List<ToastCardState> out = new ArrayList<>(activeToasts.size());
        float inDur = 0.24f;
        float outDur = 0.24f;
        for (LiveToast t : activeToasts) {
            float slide;
            float alpha;
            if (t.age < inDur) {
                float u = Math.max(0f, Math.min(1f, t.age / inDur));
                slide = 1f - (float) Math.pow(1f - u, 3);
                alpha = Math.min(1f, u * 1.4f);
            } else if (t.age < inDur + t.holdDuration) {
                slide = 1f;
                alpha = 1f;
            } else {
                float u = Math.max(0f, Math.min(1f, (t.age - inDur - t.holdDuration) / outDur));
                slide = 1f - u * u;
                alpha = 1f - u;
            }
            out.add(
                    new ToastCardState(
                            t.kind, t.accentArgb, t.title, t.detail, slide, alpha, t.yOffset));
        }
        return out;
    }

    private static boolean isLocalConfirmBufferActive(TableSnapshot snap) {
        if (snap.phase() != MatchPhase.ACTION_BUFFER) return false;
        if (snap.activeSeat() != snap.viewerSeat()) return false;
        BufferKind k = snap.bufferKind();
        return k == BufferKind.PRE_DRAW
                || k == BufferKind.PRE_WHEEL
                || k == BufferKind.PRE_STARTIDE;
    }

    private static String confirmButtonLabel(TableSnapshot snap) {
        return switch (snap.bufferKind()) {
            case PRE_DRAW -> {
                int cnt = Math.max(1, snap.pendingDrawStack());
                yield "补牌 +" + cnt + " · 立即摸";
            }
            case PRE_WHEEL -> "转盘 · 立即开转";
            case PRE_STARTIDE -> "星潮 · 立即判定";
            default -> "";
        };
    }

    private static int confirmButtonAccent(TableSnapshot snap) {
        return switch (snap.bufferKind()) {
            case PRE_DRAW -> snap.pendingDrawStack() >= 2 ? 0xFFD99A2E : 0xFFE4C98E;
            case PRE_WHEEL -> StarlampOverlayRenderer.GOLD_BRIGHT;
            case PRE_STARTIDE -> StarlampOverlayRenderer.DIAMOND_ICE;
            default -> StarlampOverlayRenderer.GOLD_BRIGHT;
        };
    }

    private static float computeBufferRingProgress(TableSnapshot snap) {
        float totalMs = Math.max(250f, snap.phaseTotalTicks() * 50f);
        return Math.max(0f, Math.min(1f, StarlampClientState.phaseElapsedMs() / totalMs));
    }

    // =========================================================================
    // Mouse Input: Drag-to-Play Gesture, Bubble Drawer, Color Picker, Folios
    // =========================================================================

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);
        TableSnapshot snap = StarlampClientState.snapshot();
        if (snap == null) return false;
        updateVirtualDimensions();
        float vx = toVirtualX(mouseX);
        float vy = toVirtualY(mouseY);
        lastMouseVx = vx;
        lastMouseVy = vy;
        Minecraft mc = Minecraft.getInstance();

        if (snap.phase() == MatchPhase.LOBBY) {
            if (modalEnterT < .26f) return true;
            return handleLobbyClick(mc, snap, vx, vy);
        }
        if (snap.phase() == MatchPhase.FINISHED) {
            if (modalEnterT < .1f || rematchPending) return true;
            return handleResultClick(mc, snap, vx, vy);
        }

        leaveArmedUntil = 0;
        // 1. Floating interactive confirm button (PRE_DRAW / PRE_WHEEL / PRE_STARTIDE)
        if (isLocalConfirmBufferActive(snap)
                && inRect(
                        vx,
                        vy,
                        StarlampOverlayRenderer.floatingConfirmButtonRect(virtualW, VIRTUAL_H))) {
            if (input.pending()) return true;
            StarlampClientState.playLocalUiClick(mc);
            input.submit(snap, -1, timeSeconds());
            StarlampNetwork.sendActionToServer(tablePos, ActionType.CONFIRM_BUFFER, 0, "");
            return true;
        }

        // 2. Color Picker Modal click
        if (snap.phase() == MatchPhase.CHOOSING_COLOR && snap.activeSeat() == snap.viewerSeat()) {
            int sector = hitTestColorWheel(vx, vy, virtualW * 0.5f, VIRTUAL_H * 0.43f);
            if (sector >= 0) {
                if (input.pending()) return true;
                input.submit(snap, -1, timeSeconds());
                CardColor chosen = StarlampDial.suit(sector);
                colorPickFlashSector = sector;
                colorPickFlashStartMs = System.currentTimeMillis();
                // The server broadcasts COLOR_PICK, so acknowledge the press with a short tap.
                StarlampClientState.playLocalUiClick(mc);
                StarlampNetwork.sendActionToServer(
                        tablePos, ActionType.PICK_COLOR, chosen.ordinal(), "");
                return true;
            }
            return false;
        }

        // 2. Bottom-left bubble toggle button (28, h - 72, 42x42)
        if (inRect(vx, vy, 28f, VIRTUAL_H - 72f, 42f, 42f)) {
            bubbleMenuOpen = !bubbleMenuOpen;
            StarlampClientState.playLocalUiClick(mc);
            return true;
        }

        // 3. Expanded quick-bubble menu click
        if (bubbleMenuOpen) {
            int row = hitTestBubbleMenuRow(vx, vy);
            if (row >= 0 && row < StarlampOverlayRenderer.QUICK_BUBBLES.length) {
                StarlampNetwork.sendActionToServer(
                        tablePos,
                        ActionType.SEND_BUBBLE,
                        0,
                        StarlampOverlayRenderer.QUICK_BUBBLES[row]);
                bubbleMenuOpen = false;
                return true;
            }
            bubbleMenuOpen = false;
            return true;
        }

        // 4. Begin drag gesture on a hand card (NEVER plays on single click!)
        if (snap.phase() == MatchPhase.PLAYING_TURN
                && snap.activeSeat() == snap.viewerSeat()
                && !input.pending()
                && sameCardSequence(lastSyncedHand, snap.ownHand())) {
            int idx = hitTestHandAnims(vx, vy);
            if (fan.pinned() && hoveredCardIndex >= 0 && hoveredCardIndex != idx) return true;
            if (idx >= 0 && idx < handAnims.size()) {
                HandCardAnim hc = handAnims.get(idx);
                lamp.engage();
                dragIndex = idx;
                dragCard = hc.card;
                dragActive = false;
                dragPressVx = vx;
                dragPressVy = vy;
                dragGrabOffsetX = hc.x - vx;
                dragGrabOffsetY = hc.y - vy;
                dragPosX = hc.x;
                dragPosY = hc.y;
                dragVelX = 0f;
                dragAngleDeg = hc.angleDeg;
                StarlampClientState.playCardPickUp(mc);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        TableSnapshot snap = StarlampClientState.snapshot();
        if (snap == null
                || input.pending()
                || dragIndex >= 0
                || bubbleMenuOpen
                || delta == 0
                || snap.phase() == MatchPhase.CHOOSING_COLOR
                || snap.phase() == MatchPhase.LOBBY
                || snap.phase() == MatchPhase.FINISHED
                || (opening >= 0 && opening < 2.25f)
                || !sameCardSequence(lastSyncedHand, snap.ownHand())) return false;
        updateVirtualDimensions();
        float x = toVirtualX(mouseX), y = toVirtualY(mouseY);
        if (!StarlampFan.crowded(virtualW, handAnims.size()) || y < VIRTUAL_H - 228) return false;
        int current = hoverSlot(x, y);
        if (current < 0) return false;
        hoveredCardIndex = fan.scroll(x, virtualW, handAnims.size(), current, delta);
        return true;
    }

    @Override
    public boolean mouseDragged(
            double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button != 0 || dragIndex < 0) {
            return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }
        updateVirtualDimensions();
        float vx = toVirtualX(mouseX);
        float vy = toVirtualY(mouseY);
        lastMouseVx = vx;
        lastMouseVy = vy;

        if (!dragActive && Math.hypot(vx - dragPressVx, vy - dragPressVy) >= DRAG_ACTIVATE_DIST) {
            dragActive = true;
        }
        // Position is advanced during the frame. Updating it in both callbacks erases
        // the cursor velocity before it can contribute to tilt and release.
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button != 0 || dragIndex < 0) {
            return super.mouseReleased(mouseX, mouseY, button);
        }
        TableSnapshot snap = StarlampClientState.snapshot();
        updateVirtualDimensions();
        float vx = toVirtualX(mouseX);
        float vy = toVirtualY(mouseY);
        lastMouseVx = vx;
        lastMouseVy = vy;
        Minecraft mc = Minecraft.getInstance();

        int idx = dragIndex;
        float travel = (float) Math.hypot(vx - dragPressVx, vy - dragPressVy);
        boolean wasDragging = dragActive || travel >= DRAG_ACTIVATE_DIST;
        if (wasDragging) {
            dragPosX = vx + dragGrabOffsetX;
            dragPosY = vy + dragGrabOffsetY;
        }
        float releaseX =
                dragPosX
                        + (reduced
                                ? 0
                                : Mth.clamp(virtualW * .5f - dragPosX, -90, 90)
                                        * .15f
                                        * playZoneGlow);
        float releaseY = dragPosY - (reduced ? 0 : 9f * playZoneGlow);
        float releaseAngle = dragAngleDeg;

        if (snap != null
                && wasDragging
                && idx >= 0
                && idx < handAnims.size()
                && !input.pending()
                && sameCardSequence(lastSyncedHand, snap.ownHand())
                && reachedTable(vy)) {
            if (canPlayCardNow(snap, idx)) {
                HandCardAnim hc = handAnims.get(idx);
                flyingCards.add(
                        new FlyingCardAnim(
                                hc.card,
                                releaseX,
                                releaseY,
                                projection.pileX(virtualW),
                                projection.pileY(VIRTUAL_H),
                                releaseAngle,
                                hc.scale,
                                dragVelX,
                                reduced));
                input.submit(snap, idx, timeSeconds());
                StarlampClientState.playCardThrow(mc);
                StarlampNetwork.sendActionToServer(tablePos, ActionType.PLAY_CARD, idx, "");
            } else {
                // Soft shake + elastic snap-back to hand slot when unplayable
                handAnims.get(idx).shakeTime = reduced ? 0 : 0.34f;
                StarlampClientState.playCardReject(mc);
            }
        }

        cancelDrag();
        return true;
    }

    private boolean reachedTable(float y) {
        return StarlampInteraction.inReleaseZone(dragPressVy, y, dragPosY, VIRTUAL_H);
    }

    private void cancelDrag() {
        dragIndex = -1;
        dragCard = null;
        dragActive = false;
        dragVelX = 0f;
        playZoneGlow = 0f;
        rejectHintAlpha = 0f;
    }

    private boolean canPlayCardNow(TableSnapshot snap, int handIndex) {
        if (snap == null) return false;
        if (snap.phase() != MatchPhase.PLAYING_TURN || snap.activeSeat() != snap.viewerSeat()) {
            return false;
        }
        boolean[] mask = snap.ownPlayableMask();
        return mask != null && handIndex >= 0 && handIndex < mask.length && mask[handIndex];
    }

    private boolean handleLobbyClick(Minecraft mc, TableSnapshot snap, float vx, float vy) {
        float fx = toFolioLocalX(vx);
        float fy = toFolioLocalY(vy);

        // Top-right close X button
        if (Math.hypot(
                        fx - StarlampFolioRenderer.folioCloseCenterX(0f),
                        fy - StarlampFolioRenderer.folioCloseCenterY(0f))
                <= StarlampFolioRenderer.folioCloseRadius() + 2f) {
            StarlampClientState.playLocalUiClick(mc);
            onClose();
            return true;
        }

        // Leave table button
        if (inRect(fx, fy, StarlampFolioRenderer.lobbyLeaveRect())) {
            StarlampClientState.playLocalUiClick(mc);
            onClose();
            return true;
        }

        // Host-only controls
        boolean isHost = (snap.viewerSeat() == snap.hostSeat());
        if (!isHost) {
            return false;
        }

        int occupiedCount = 0;
        for (PublicSeat ps : snap.seats()) {
            if (ps.occupied()) occupiedCount++;
        }

        // Start match button (strictly disabled when < 2 players!)
        if (inRect(fx, fy, StarlampFolioRenderer.lobbyStartRect())) {
            if (occupiedCount >= 2) {
                StarlampClientState.playLocalUiClick(mc);
                StarlampNetwork.sendActionToServer(tablePos, ActionType.START_MATCH, 0, "");
                return true;
            }
            return false;
        }

        // 2x2 seat glass card AI add/remove buttons (1:1 shared geometry + per-seat debounce)
        long nowMs = System.currentTimeMillis();
        for (int i = 0; i < Math.min(4, snap.seats().size()); i++) {
            PublicSeat s = snap.seats().get(i);
            if (s.occupied() && s.isAi()) {
                if (inRect(fx, fy, StarlampFolioRenderer.lobbyRemoveAiRect(0f, 0f, i))) {
                    if (nowMs - lastSeatActionMs[i] >= SEAT_ACTION_COOLDOWN_MS) {
                        lastSeatActionMs[i] = nowMs;
                        StarlampClientState.playLocalUiClick(mc);
                        StarlampNetwork.sendActionToServer(tablePos, ActionType.REMOVE_AI, i, "");
                    }
                    return true;
                }
            } else if (!s.occupied()) {
                if (inRect(fx, fy, StarlampFolioRenderer.lobbyAddAiRect(0f, 0f, i))) {
                    if (nowMs - lastSeatActionMs[i] >= SEAT_ACTION_COOLDOWN_MS) {
                        lastSeatActionMs[i] = nowMs;
                        StarlampClientState.playLocalUiClick(mc);
                        StarlampNetwork.sendActionToServer(tablePos, ActionType.ADD_AI, i, "");
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private boolean handleResultClick(Minecraft mc, TableSnapshot snap, float vx, float vy) {
        float fx = toFolioLocalX(vx);
        float fy = toFolioLocalY(vy);

        if (Math.hypot(
                        fx - StarlampFolioRenderer.folioCloseCenterX(0f),
                        fy - StarlampFolioRenderer.folioCloseCenterY(0f))
                <= StarlampFolioRenderer.folioCloseRadius() + 2f) {
            StarlampClientState.playLocalUiClick(mc);
            onClose();
            return true;
        }
        if (inRect(fx, fy, StarlampFolioRenderer.resultLeaveRect())) {
            StarlampClientState.playLocalUiClick(mc);
            onClose();
            return true;
        }
        boolean isHost = (snap.viewerSeat() == snap.hostSeat());
        if (isHost && inRect(fx, fy, StarlampFolioRenderer.resultAgainRect())) {
            StarlampClientState.playLocalUiClick(mc);
            rematchPending = true;
            rematchAt = timeSeconds();
            StarlampNetwork.sendActionToServer(tablePos, ActionType.REMATCH, 0, "");
            return true;
        }
        return false;
    }

    private int hitTestColorWheel(float vx, float vy, float cx, float cy) {
        return StarlampDial.hit(vx - cx, vy - cy, colorWheelOpenT, colorSectorHoverT);
    }

    private int hitTestBubbleMenuRow(float vx, float vy) {
        float pw = 164f;
        float rowH = 34f;
        float headerH = 32f;
        int n = StarlampOverlayRenderer.QUICK_BUBBLES.length;
        float ph = headerH + n * rowH + 8f;
        float px = 28f;
        float py = (VIRTUAL_H - 72f) - ph - 10f;
        if (!inRect(vx, vy, px, py + headerH + 4f, pw, n * rowH)) {
            return -1;
        }
        int idx = (int) ((vy - (py + headerH + 4f)) / rowH);
        return (idx >= 0 && idx < n) ? idx : -1;
    }

    private int hoverSlot(float x, float y) {
        int n = handAnims.size();
        if (n >= 2
                && StarlampFan.crowded(virtualW, n)
                && y >= VIRTUAL_H - 199
                && y <= VIRTUAL_H - 18
                && x >= fan.center(virtualW, n, 0) - 51
                && x <= fan.center(virtualW, n, n - 1) + 51) {
            int i = fan.at(virtualW, n, x);
            HandCardAnim candidate = handAnims.get(i);
            if (!candidate.newlyDealt && candidate.alpha > .4f) return i;
        }
        return hitTestHandAnims(x, y);
    }

    /** Hit-tests live hand card positions right-to-left (topmost overlapping card first). */
    private int hitTestHandAnims(float vx, float vy) {
        int n = handAnims.size();
        if (n == 0) return -1;
        float halfW = 52f;
        float halfH = 74f;
        // Check currently hovered card first so moving inside an enlarged card doesn't jitter
        if (hoveredCardIndex >= 0 && hoveredCardIndex < n) {
            HandCardAnim hc = handAnims.get(hoveredCardIndex);
            if (hc.alpha > 0.2f && hitCardBox(vx, vy, hc, halfW * hc.scale, halfH * hc.scale)) {
                return hoveredCardIndex;
            }
        }
        for (int i = n - 1; i >= 0; i--) {
            HandCardAnim hc = handAnims.get(i);
            if (hc.alpha <= 0.2f) continue;
            if (hitCardBox(vx, vy, hc, halfW * hc.scale, halfH * hc.scale)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean hitCardBox(
            float vx, float vy, HandCardAnim hc, float halfW, float halfH) {
        float dx = vx - hc.x;
        float dy = vy - hc.y;
        double rad = Math.toRadians(-hc.angleDeg);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);
        float lx = dx * cos - dy * sin;
        float ly = dx * sin + dy * cos;
        return Math.abs(lx) <= halfW && ly >= -halfH - 8f && ly <= halfH + 8f;
    }

    private static boolean inRect(float x, float y, Rect r) {
        return x >= r.getLeft() && x <= r.getRight() && y >= r.getTop() && y <= r.getBottom();
    }

    private static boolean inRect(float x, float y, float rx, float ry, float rw, float rh) {
        return x >= rx && x <= rx + rw && y >= ry && y <= ry + rh;
    }

    // =========================================================================
    // Snapshot -> Overlay Renderer View-Model Mapping
    // =========================================================================

    /**
     * Collects ONLY actually occupied seats in clockwise order starting from local viewer (slot 0 =
     * bottom/90 deg). Zero ghost empty seats!
     */
    private List<CompassSeat> buildDynamicCompassSeats(TableSnapshot snap) {
        int viewer = Math.max(0, snap.viewerSeat());
        int totalSeats = snap.seats().size();
        List<CompassSeat> result = new ArrayList<>(4);
        for (int offset = 0; offset < Math.min(4, totalSeats); offset++) {
            int worldSeatIdx = Math.floorMod(viewer + offset, 4);
            PublicSeat ps = snap.seats().get(worldSeatIdx);
            if (!ps.occupied()) continue;
            result.add(
                    new CompassSeat(
                            worldSeatIdx,
                            ps.name(),
                            ps.isAi(),
                            avatarFor(ps.avatarVariant(), ps.isAi()),
                            !ps.isAi() ? StarlampSkinCache.getPlayerHead(ps.playerUuid()) : null,
                            ps.cardCount(),
                            worldSeatIdx == snap.activeSeat(),
                            ps.bubbleText()));
        }
        return result;
    }

    private HudState buildHudState(TableSnapshot snap) {
        List<CompassSeat> compassSeats = frameSeats;
        String casterName =
                (snap.starTideCasterSeat() >= 0 && snap.starTideCasterSeat() < snap.seats().size())
                        ? snap.seats().get(snap.starTideCasterSeat()).name()
                        : "";
        return new HudState(
                compassSeats,
                snap.ownHand(),
                snap.ownPlayableMask(),
                hoveredCardIndex,
                snap.activeColor(),
                snap.counterClockwise(),
                snap.pendingDrawStack(),
                snap.starTideActive(),
                casterName,
                bubbleMenuOpen,
                hoveredBubbleIndex);
    }

    private HudAnimState buildHudAnimState(TableSnapshot snap, HudState hud) {
        List<BubbleVisual> bubbles = new ArrayList<>();
        int viewer = Math.max(0, snap.viewerSeat());
        for (int i = 0; i < hud.seats().size(); i++) {
            CompassSeat cs = hud.seats().get(i);
            BubbleTrack track = speechBubbles.get(cs.worldSeatIndex());
            if (track != null && track.alpha > 0.01f && !track.text.isEmpty()) {
                int relOff = Math.floorMod(cs.worldSeatIndex() - viewer, 4);
                bubbles.add(
                        new BubbleVisual(
                                i, relOff, cs.activeTurn(), track.text, track.alpha, track.slideY));
            }
        }

        List<RenderedHandCard> renderedHand = new ArrayList<>(handAnims.size());
        for (int i = 0; i < handAnims.size(); i++) {
            HandCardAnim hc = handAnims.get(i);
            renderedHand.add(
                    new RenderedHandCard(
                            hc.card,
                            hc.x,
                            hc.y,
                            hc.angleDeg,
                            hc.scale,
                            hc.alpha,
                            hc.hoverT,
                            i == dragIndex && dragActive,
                            hc.playReady,
                            hc.playable,
                            hc.wave,
                            hc.flip));
        }

        List<FlyingCardVisual> flying = new ArrayList<>(flyingCards.size());
        for (FlyingCardAnim fc : flyingCards) {
            float t = Mth.clamp(fc.elapsed / fc.duration, 0f, 1f);
            float e = 1 - (1 - t) * (1 - t);
            float bend = 4 * t * (1 - t);
            float cx = Mth.lerp(e, fc.startX, fc.targetX) + fc.drift * bend;
            float cy = Mth.lerp(e, fc.startY, fc.targetY) - (reduced ? 0 : 39) * bend;
            float ang = Mth.lerp(e, fc.startAngle, 0) + fc.drift * .30f * bend;
            float sc = Mth.lerp(e, fc.startScale, .86f) + (reduced ? 0 : .05f * bend);
            float alpha = 1 - StarlampMotionArt.smooth(t, .60f, 1);
            flying.add(new FlyingCardVisual(fc.card, cx, cy, ang, sc, alpha, t));
        }

        float[] activeArr = new float[hud.seats().size()];
        for (int i = 0; i < activeArr.length; i++) {
            activeArr[i] = seatActiveT[i];
        }

        return new HudAnimState(
                hudEnterAlpha,
                compassRingAngleDeg,
                hasCompassRingAngle,
                blendedSuitColor,
                dirBlend,
                centerBadgeScale,
                activeArr,
                prevActivePlaqueSeat,
                plaqueSwapT,
                bubbleBtnHover,
                bubbleMenuOpenT,
                bubbleGlideRow,
                bubbleGlideAlpha,
                bubbles,
                renderedHand,
                flying,
                playZoneGlow,
                rejectHintAlpha,
                rejectHintText);
    }

    private List<LobbySeat> buildLobbySeats(TableSnapshot snap) {
        List<LobbySeat> list = new ArrayList<>(4);
        for (int i = 0; i < Math.min(4, snap.seats().size()); i++) {
            PublicSeat ps = snap.seats().get(i);
            boolean host = (i == snap.hostSeat());
            String role =
                    !ps.occupied()
                            ? ""
                            : (ps.isAi() ? "冬驿牌友 · 适中" : (host ? "人类旅人 · 主位" : "人类旅人 · 已入座"));
            list.add(
                    new LobbySeat(
                            SEAT_SHORT[i],
                            SEAT_TITLE[i],
                            ps.occupied(),
                            host,
                            ps.isAi(),
                            avatarFor(ps.avatarVariant(), ps.isAi()),
                            ps.occupied() && !ps.isAi()
                                    ? StarlampSkinCache.getPlayerHead(ps.playerUuid())
                                    : null,
                            ps.name(),
                            role));
        }
        return list;
    }

    private List<ResultEntry> buildResultEntries(TableSnapshot snap) {
        List<ResultEntry> list = new ArrayList<>(snap.rankings().size());
        for (RankSummary r : snap.rankings()) {
            list.add(
                    new ResultEntry(
                            r.rank(),
                            r.name(),
                            r.isHost(),
                            r.isAi(),
                            avatarFor(r.avatarVariant(), r.isAi()),
                            !r.isAi() ? StarlampSkinCache.getPlayerHead(r.playerUuid()) : null,
                            r.remainingCards(),
                            r.note()));
        }
        return list;
    }

    private static AvatarKind avatarFor(int variant, boolean isAi) {
        if (isAi) {
            return switch (Math.floorMod(variant, 4)) {
                case 0 -> AvatarKind.AI_OWL;
                case 1 -> AvatarKind.AI_FOX;
                case 2 -> AvatarKind.AI_SQUIRREL;
                default -> AvatarKind.AI_DEER;
            };
        }
        return (variant % 2 == 0) ? AvatarKind.PLAYER_RABBIT : AvatarKind.PLAYER_CLOUD;
    }

    // =========================================================================
    // Math & Animation Utilities
    // =========================================================================

    private static float dampFactor(float lambda, float dt) {
        return 1f - (float) Math.exp(-lambda * dt);
    }

    private static float moveTowardSmooth(float current, float target, float lambda, float dt) {
        float next = current + (target - current) * dampFactor(lambda, dt);
        return Math.abs(next - target) < 0.0005f ? target : next;
    }

    private static float wrapAngle180(float deg) {
        float a = deg % 360f;
        if (a > 180f) a -= 360f;
        if (a < -180f) a += 360f;
        return a;
    }

    private static float staggerProgress(float elapsed, float delay, float duration) {
        if (elapsed <= delay) return 0f;
        return Math.min(1f, (elapsed - delay) / Math.max(0.01f, duration));
    }

    private static boolean sameCardSequence(List<StarlampCard> a, List<StarlampCard> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).equals(b.get(i))) return false;
        }
        return true;
    }

    private static int findCardIndex(List<HandCardAnim> anims, StarlampCard card) {
        if (card == null) return -1;
        for (int i = 0; i < anims.size(); i++) {
            if (card.equals(anims.get(i).card)) return i;
        }
        return -1;
    }
}

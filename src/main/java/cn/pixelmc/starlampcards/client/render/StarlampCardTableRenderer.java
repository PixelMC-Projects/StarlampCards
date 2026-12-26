/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.render;

import cn.pixelmc.starlampcards.block.StarlampCardTableBlockEntity;
import cn.pixelmc.starlampcards.client.StarlampTableScreen;
import cn.pixelmc.starlampcards.client.ui.StarlampDeal;
import cn.pixelmc.starlampcards.entity.StarlampSeatEntity;
import cn.pixelmc.starlampcards.client.ui.StarlampLanding;
import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.MatchPhase;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

/**
 * True 3D tabletop BlockEntityRenderer for the 3x3 Starlamp Card Table. Renders:
 *
 * <ol>
 *   <li>Seated 3D Winter-Station AI companions (Snowy Owl, Silver Fox, Chestnut Squirrel, Frost
 *       Deer) on their respective chair cushions with breathing, active-turn head tracking, forward
 *       lean, card-throw arm swings, and victory celebration hops.
 *   <li>Live center discard stack flat on the octagonal felt mat (Y = 13.18/16), smoothly oriented
 *       toward the local player or nearby spectator.
 *   <li>Per-seat 3D mini card-back fans (up to 7 fanned cards) held in front of every seated AI and
 *       human player so first-person, third-person, and bystander views show the whole table
 *       playing.
 *   <li>Parabolic 3D flying card animations for PLAY_CARD (0.38s seat -> center discard) and
 *       DRAW_CARD (0.35s wooden SE draw tray -> seat hand).
 * </ol>
 */
public final class StarlampCardTableRenderer
        implements BlockEntityRenderer<StarlampCardTableBlockEntity> {
    // Tabletop felt compass mat top is Y = 13.06/16 = 0.81625; place stack flush above with zero
    // z-fighting
    private static final float TABLE_TOP_Y = 13.18f / 16.0f;
    private static final float CARD_HALF_W = 0.165f;
    private static final float CARD_HALF_H = 0.238f;

    // Mini 3D hand-fan card dimensions (proportional 1:1.44 ratio, clear of AI faces)
    private static final float MINI_HALF_W = 0.062f;
    private static final float MINI_HALF_H = 0.089f;
    private static final int MAX_FAN_CARDS = 7;

    // Exact wooden draw card tray top center from starlamp_card_table.json (card_top_back)
    private static final float DRAW_TRAY_X = 15.25f / 16.0f;
    private static final float DRAW_TRAY_Y = 14.88f / 16.0f;
    private static final float DRAW_TRAY_Z = 14.75f / 16.0f;
    private static final float DRAW_TRAY_YAW_DEG = -22.5f;

    // Action telemetry types agreed with engine-net
    private static final int ACTION_PLAY_CARD = 1;
    private static final int ACTION_DRAW_CARD = 2;
    private static final int ACTION_WIN = 3;

    // Flying card animation durations (seconds)
    private static final float PLAY_FLIGHT_SEC = StarlampLanding.PLAY_FLIGHT_SECONDS;
    private static final float DRAW_FLIGHT_SEC = 0.35f;
    private static final float PLAY_SWING_SEC = 0.42f;
    private static final float DRAW_REACH_SEC = 0.34f;

    // Per-table client visual state keyed by master BlockPos
    private static final Map<BlockPos, TableVisualState> TABLE_STATES = new HashMap<>();
    private static long lastPruneNs = 0L;

    public StarlampCardTableRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public int getViewDistance() {
        return 64;
    }

    @Override
    public void render(
            StarlampCardTableBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay) {
        long nowNs = System.nanoTime();
        TableVisualState state =
                TABLE_STATES.computeIfAbsent(
                        be.getBlockPos().immutable(), p -> new TableVisualState(nowNs));
        float dt = state.advanceTime(nowNs);
        pruneStaleStatesIfNeeded(nowNs);

        MatchPhase phase = be.getClientPhase();
        int activeSeat = be.getClientActiveSeat();
        float facingDeg = computeFacingDegreesTowardLocalViewer(be);
        float deal = be.clientDealSeconds(nowNs);
        if (deal >= 0 && StarlampTableScreen.reducedMotion()) deal = -1;
        boolean viewerThrow =
                Minecraft.getInstance().screen instanceof StarlampTableScreen table
                        && table.carryingCard(be.getBlockPos(), be.getClientLastActionSeat());
        int discardLayers = Math.min(3, Math.max(0, be.getClientDiscardCount() - 1));

        // Poll action telemetry and update flights + AI pose smoothing
        StarlampTableScreen open =
                Minecraft.getInstance().screen instanceof StarlampTableScreen current
                                && Minecraft.getInstance().options.getCameraType().isFirstPerson()
                        ? current
                        : null;
        int hiddenSeat = open == null ? -1 : open.localSeat(be.getBlockPos());
        if (hiddenSeat >= 0) {
            open.projection()
                    .sample(
                            RenderSystem.getProjectionMatrix(),
                            poseStack.last().pose(),
                            DRAW_TRAY_X,
                            DRAW_TRAY_Y,
                            DRAW_TRAY_Z,
                            TABLE_TOP_Y + discardLayers * .0045f + .008f,
                            .5f + seatDirX(hiddenSeat) * CARD_HALF_H,
                            .5f + seatDirZ(hiddenSeat) * CARD_HALF_H);
        }
        state.pollActions(be, facingDeg, discardLayers, viewerThrow, hiddenSeat);
        state.updateAnimations(be, phase, activeSeat, dt);

        // 1. Render all seated 3D Winter-Station AI companions (visible in LOBBY, match, and
        // FINISHED!)
        for (int i = 0; i < StarlampMatchEngine.MAX_SEATS; i++) {
            if (be.isClientSeatOccupied(i) && be.isClientSeatAi(i)) {
                renderAiCompanionAtSeat(be, state, i, phase, poseStack, bufferSource, packedLight);
            }
        }

        if (phase == MatchPhase.LOBBY) {
            return;
        }

        // The local first-person hand already lives in the interactive HUD. Keep the backs
        // present for other seats, spectators and third-person views.
        ResourceLocation backLoc = StarlampCardTextureCache.getCardTexture(null, null);
        for (int i = 0; i < StarlampMatchEngine.MAX_SEATS; i++) {
            if (i != hiddenSeat && be.isClientSeatOccupied(i)) {
                int cardCount = be.getClientSeatCardCount(i);
                if (cardCount > 0) {
                    renderSeatHandFan(
                            i,
                            be.isClientSeatAi(i),
                            cardCount,
                            state.turnLean[i],
                            deal,
                            backLoc,
                            poseStack,
                            bufferSource,
                            packedLight);
                }
            }
        }

        // 3. Render central discard pile (holding previous top card while a PLAY_CARD is still
        // mid-air)
        StarlampCard displayTop =
                (viewerThrow || state.hasActivePlayFlight()) && state.settledTopCard != null
                        ? state.settledTopCard
                        : be.getClientTopDiscard();
        CardColor displayWild =
                (viewerThrow || state.hasActivePlayFlight()) && state.settledTopCard != null
                        ? state.settledTopWild
                        : be.getClientTopWildColor();
        if (deal >= 0 && deal < StarlampDeal.LAND && displayTop != null) {
            if (deal >= StarlampDeal.FLIP)
                renderOpeningCard(
                        displayTop, deal, facingDeg, backLoc, poseStack, bufferSource, packedLight);
        } else if (displayTop != null) {
            renderDiscardPile(
                    displayTop,
                    displayWild,
                    discardLayers,
                    facingDeg,
                    backLoc,
                    poseStack,
                    bufferSource,
                    packedLight);
        }

        // 4. Render active 3D parabolic flying cards (PLAY_CARD & DRAW_CARD)
        if (!state.flights.isEmpty()) {
            renderFlyingCards(state, facingDeg, backLoc, poseStack, bufferSource, packedLight);
        }
    }

    private static void renderAiCompanionAtSeat(
            StarlampCardTableBlockEntity be,
            TableVisualState state,
            int seatIndex,
            MatchPhase phase,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight) {
        float chairDist = (float) StarlampSeatEntity.CHAIR_DIST;
        float cushionTopY = (float) StarlampSeatEntity.CUSHION_TOP_Y;
        float sx = 0.5f + seatDirX(seatIndex) * chairDist;
        float sz = 0.5f + seatDirZ(seatIndex) * chairDist;
        float seatRotY = seatFacingInwardRotY(seatIndex);

        boolean victorious =
                phase == MatchPhase.FINISHED
                        && ((be.getClientLastActionType() == ACTION_WIN
                                        && be.getClientLastActionSeat() == seatIndex)
                                || be.getClientSeatCardCount(seatIndex) == 0);

        float playProg =
                state.playSwingTimer[seatIndex] > 0.0f
                        ? (1.0f - state.playSwingTimer[seatIndex] / PLAY_SWING_SEC)
                        : 0.0f;
        float drawProg =
                state.drawReachTimer[seatIndex] > 0.0f
                        ? (1.0f - state.drawReachTimer[seatIndex] / DRAW_REACH_SEC)
                        : 0.0f;

        StarlampAiDollRenderer.DollAnimPose anim =
                new StarlampAiDollRenderer.DollAnimPose(
                        state.elapsedSec,
                        seatIndex,
                        state.headYaw[seatIndex],
                        state.headPitch[seatIndex],
                        state.turnLean[seatIndex],
                        playProg,
                        drawProg,
                        victorious);

        poseStack.pushPose();
        poseStack.translate(sx, cushionTopY, sz);
        poseStack.mulPose(Axis.YP.rotationDegrees(seatRotY));
        StarlampAiDollRenderer.renderDoll(
                be.getClientSeatAvatarVariant(seatIndex),
                anim,
                poseStack,
                bufferSource,
                packedLight);
        poseStack.popPose();
    }

    private static void renderSeatHandFan(
            int seatIndex,
            boolean isAi,
            int cardCount,
            float turnLean,
            float deal,
            ResourceLocation backLoc,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight) {
        int shown = Math.min(MAX_FAN_CARDS, cardCount);
        float radius = isAi ? (0.855f - turnLean * 0.03f) : 0.755f;
        float fanY = isAi ? (0.892f - turnLean * 0.01f) : (TABLE_TOP_Y + 0.095f);
        float sx = 0.5f + seatDirX(seatIndex) * radius;
        float sz = 0.5f + seatDirZ(seatIndex) * radius;
        float seatRotY = seatFacingInwardRotY(seatIndex);

        poseStack.pushPose();
        poseStack.translate(sx, fanY, sz);
        poseStack.mulPose(Axis.YP.rotationDegrees(seatRotY));
        // Tilt card backs gently toward table center (natural held angle)
        poseStack.mulPose(Axis.XP.rotationDegrees(isAi ? 16.0f : 24.0f));

        float totalSpreadDeg = shown <= 1 ? 0.0f : Math.min(46.0f, (shown - 1) * 8.2f);
        float xStep = shown <= 1 ? 0.0f : Math.min(0.034f, 0.19f / (shown - 1));
        float mid = (shown - 1) * 0.5f;

        float localDeal = deal - .036f * seatIndex;
        int landed = shown;
        for (int idx = 0; idx < shown; idx++) {
            if (deal >= 0 && StarlampDeal.card(localDeal, idx) < 1) {
                landed = idx;
                break;
            }
            float offset = idx - mid;
            float norm = shown <= 1 ? 0.0f : (offset / mid);
            float cardRollDeg = -norm * (totalSpreadDeg * 0.5f);
            float cardX = offset * xStep;
            float cardY = -norm * norm * 0.018f;
            float cardZ = idx * 0.0024f; // slight depth layering prevents z-fighting

            poseStack.pushPose();
            poseStack.translate(cardX, cardY, cardZ);
            poseStack.mulPose(Axis.ZP.rotationDegrees(cardRollDeg));
            // Stand card upright (local +Z faces table center, local +Y is card top)
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
            drawDoubleSidedCardQuad(
                    poseStack,
                    bufferSource,
                    backLoc,
                    backLoc,
                    MINI_HALF_W,
                    MINI_HALF_H,
                    packedLight);
            poseStack.popPose();
        }

        poseStack.popPose();
        if (landed >= shown) return;

        // In-flight cards leave the actual tray in table coordinates, then meet the
        // precise fan transform above. Only a card back is ever sent to this path.
        float tilt = isAi ? 16 : 24;
        float cosT = Mth.cos(tilt * Mth.DEG_TO_RAD), sinT = Mth.sin(tilt * Mth.DEG_TO_RAD);
        float cosY = Mth.cos(seatRotY * Mth.DEG_TO_RAD), sinY = Mth.sin(seatRotY * Mth.DEG_TO_RAD);
        for (int idx = landed; idx < shown; idx++) {
            float p = StarlampDeal.card(localDeal, idx);
            if (p <= 0) break;
            float ease = p * p * (3 - 2 * p);
            float lift = 4 * p * (1 - p);
            float norm = shown <= 1 ? 0 : (idx - mid) / mid;
            float cardX = (idx - mid) * xStep;
            float cardY = -norm * norm * .018f;
            float cardZ = idx * .0024f;
            float tz = cardY * sinT + cardZ * cosT;
            float ex = sx + cardX * cosY + tz * sinY;
            float ey = fanY + cardY * cosT - cardZ * sinT;
            float ez = sz - cardX * sinY + tz * cosY;
            poseStack.pushPose();
            poseStack.translate(
                    Mth.lerp(ease, DRAW_TRAY_X, ex),
                    Mth.lerp(ease, DRAW_TRAY_Y, ey) + .21f * lift,
                    Mth.lerp(ease, DRAW_TRAY_Z, ez));
            poseStack.mulPose(
                    Axis.YP.rotationDegrees(lerpAngleDeg(ease, DRAW_TRAY_YAW_DEG, seatRotY)));
            poseStack.mulPose(Axis.XP.rotationDegrees(tilt * ease));
            poseStack.mulPose(
                    Axis.ZP.rotationDegrees(-norm * totalSpreadDeg * .5f * ease - 12 * lift));
            poseStack.mulPose(Axis.XP.rotationDegrees(90 * ease));
            drawDoubleSidedCardQuad(
                    poseStack,
                    bufferSource,
                    backLoc,
                    backLoc,
                    MINI_HALF_W,
                    MINI_HALF_H,
                    packedLight);
            poseStack.popPose();
        }
    }

    private static void renderOpeningCard(
            StarlampCard card,
            float sec,
            float facing,
            ResourceLocation back,
            PoseStack pose,
            MultiBufferSource source,
            int light) {
        float t = (sec - StarlampDeal.FLIP) / (StarlampDeal.LAND - StarlampDeal.FLIP);
        float p = t * t * (3 - 2 * t), lift = 4 * t * (1 - t);
        ResourceLocation face = StarlampCardTextureCache.getCardTexture(card, null);
        pose.pushPose();
        pose.translate(
                Mth.lerp(p, DRAW_TRAY_X, .5f),
                Mth.lerp(p, DRAW_TRAY_Y, TABLE_TOP_Y + .005f) + lift * .34f,
                Mth.lerp(p, DRAW_TRAY_Z, .5f));
        pose.mulPose(Axis.YP.rotationDegrees(lerpAngleDeg(p, DRAW_TRAY_YAW_DEG, facing)));
        pose.mulPose(Axis.ZP.rotationDegrees(180 * (1 - p)));
        float scale = .43f + .57f * p;
        pose.scale(scale, scale, scale);
        drawDoubleSidedCardQuad(pose, source, face, back, CARD_HALF_W, CARD_HALF_H, light);
        pose.popPose();
    }

    private static void renderDiscardPile(
            StarlampCard top,
            @Nullable CardColor topWild,
            int layers,
            float facingDeg,
            ResourceLocation backLoc,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight) {
        poseStack.pushPose();
        poseStack.translate(0.5, TABLE_TOP_Y, 0.5);

        // Draw 1-3 subtle underlying discard cards slightly fanned beneath the top card for
        // physical depth
        for (int i = 0; i < layers; i++) {
            poseStack.pushPose();
            float layerY = i * 0.0045f;
            float jitterDeg = facingDeg + ((i % 2 == 0 ? 1 : -1) * (9f + i * 5f));
            poseStack.translate(0.0, layerY, 0.0);
            poseStack.mulPose(Axis.YP.rotationDegrees(jitterDeg));
            drawFlatCardQuad(
                    poseStack, bufferSource, backLoc, CARD_HALF_W, CARD_HALF_H, packedLight);
            poseStack.popPose();
        }

        // Draw the live top discard card (including color-tinted played 焕色牌!) cleanly facing the
        // player
        ResourceLocation topLoc = StarlampCardTextureCache.getCardTexture(top, topWild);
        poseStack.pushPose();
        poseStack.translate(0.0, layers * 0.0045f + 0.005f, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(facingDeg));
        drawFlatCardQuad(poseStack, bufferSource, topLoc, CARD_HALF_W, CARD_HALF_H, packedLight);
        poseStack.popPose();

        poseStack.popPose();
    }

    private static void renderFlyingCards(
            TableVisualState state,
            float currentFacingDeg,
            ResourceLocation backLoc,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight) {
        for (FlyingCard f : state.flights) {
            float rawT = Mth.clamp(f.ageSec / f.durationSec, 0.0f, 1.0f);
            float ease = 1.0f - (float) Math.pow(1.0f - rawT, 3.0); // easeOutCubic
            float arcY = Mth.sin(rawT * Mth.PI) * f.arcHeight;

            float x = Mth.lerp(ease, f.startX, f.endX);
            float y = Mth.lerp(ease, f.startY, f.endY) + arcY;
            float z = Mth.lerp(ease, f.startZ, f.endZ);

            float targetYaw = f.isPlayCard ? currentFacingDeg : f.endYawDeg;
            float yaw = lerpAngleDeg(ease, f.startYawDeg, targetYaw);
            float pitch = Mth.lerp(ease, f.startPitchDeg, f.endPitchDeg);
            float roll = Mth.sin(rawT * Mth.PI) * f.midRollDeg;
            float scale = Mth.lerp(ease, f.startScale, f.endScale);

            ResourceLocation frontLoc =
                    f.isPlayCard && f.card != null
                            ? StarlampCardTextureCache.getCardTexture(f.card, f.wildColor)
                            : backLoc;

            poseStack.pushPose();
            poseStack.translate(x, y, z);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
            poseStack.mulPose(Axis.ZP.rotationDegrees(roll));
            poseStack.scale(scale, 1.0f, scale);
            drawDoubleSidedCardQuad(
                    poseStack,
                    bufferSource,
                    frontLoc,
                    backLoc,
                    CARD_HALF_W,
                    CARD_HALF_H,
                    packedLight);
            poseStack.popPose();
        }
    }

    // -------------------------------------------------------------------------
    // Seat Geometry & Orientation Helpers
    // -------------------------------------------------------------------------

    /** Unit X direction from table center outward to seat (0=N, 1=E, 2=S, 3=W). */
    private static float seatDirX(int seatIndex) {
        return switch (Math.floorMod(seatIndex, 4)) {
            case 1 -> 1.0f;
            case 3 -> -1.0f;
            default -> 0.0f;
        };
    }

    /** Unit Z direction from table center outward to seat (0=N, 1=E, 2=S, 3=W). */
    private static float seatDirZ(int seatIndex) {
        return switch (Math.floorMod(seatIndex, 4)) {
            case 0 -> -1.0f;
            case 2 -> 1.0f;
            default -> 0.0f;
        };
    }

    /**
     * Y-rotation in degrees so that local +Z points inward toward table center (verified via
     * (sin(a), 0, cos(a)): 0->+Z, -90->-X, 180->-Z, +90->+X).
     */
    private static float seatFacingInwardRotY(int seatIndex) {
        return switch (Math.floorMod(seatIndex, 4)) {
            case 0 -> 0.0f; // North seat faces South (+Z)
            case 1 -> -90.0f; // East seat faces West (-X)
            case 2 -> 180.0f; // South seat faces North (-Z)
            default -> 90.0f; // West seat faces East (+X)
        };
    }

    private static float computeFacingDegreesTowardLocalViewer(StarlampCardTableBlockEntity be) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null
                && mc.player.getVehicle() instanceof StarlampSeatEntity seat
                && seat.getTablePos().equals(be.getBlockPos())) {
            // Exact crisp chair orientation: 0=North(180), 1=East(90), 2=South(0), 3=West(-90)
            return switch (Math.floorMod(seat.getSeatIndex(), 4)) {
                case 0 -> 180f;
                case 1 -> 90f;
                case 2 -> 0f;
                default -> -90f;
            };
        }
        // Spectator walking around the table: orient smoothly toward camera position
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double dx = cam.x - (be.getBlockPos().getX() + 0.5);
        double dz = cam.z - (be.getBlockPos().getZ() + 0.5);
        return (float) Math.toDegrees(Math.atan2(dx, dz));
    }

    private static float lerpAngleDeg(float t, float fromDeg, float toDeg) {
        float diff = Mth.wrapDegrees(toDeg - fromDeg);
        return fromDeg + diff * t;
    }

    private static void drawFlatCardQuad(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            ResourceLocation texture,
            float halfW,
            float halfH,
            int packedLight) {
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture));
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();

        // Counter-clockwise top-facing quad (normal +Y): top(-Z, v=0), bottom(+Z, v=1), left(-X,
        // u=0), right(+X, u=1)
        vc.vertex(mat, -halfW, 0f, -halfH)
                .color(255, 255, 255, 255)
                .uv(0f, 0f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, 1f, 0f)
                .endVertex();
        vc.vertex(mat, -halfW, 0f, halfH)
                .color(255, 255, 255, 255)
                .uv(0f, 1f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, 1f, 0f)
                .endVertex();
        vc.vertex(mat, halfW, 0f, halfH)
                .color(255, 255, 255, 255)
                .uv(1f, 1f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, 1f, 0f)
                .endVertex();
        vc.vertex(mat, halfW, 0f, -halfH)
                .color(255, 255, 255, 255)
                .uv(1f, 0f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, 1f, 0f)
                .endVertex();
    }

    private static void drawDoubleSidedCardQuad(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            ResourceLocation frontTex,
            ResourceLocation backTex,
            float halfW,
            float halfH,
            int packedLight) {
        // Top (+Y) face
        VertexConsumer frontVc = bufferSource.getBuffer(RenderType.entityCutout(frontTex));
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();
        float eps = 0.0008f;

        frontVc.vertex(mat, -halfW, eps, -halfH)
                .color(255, 255, 255, 255)
                .uv(0f, 0f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, 1f, 0f)
                .endVertex();
        frontVc.vertex(mat, -halfW, eps, halfH)
                .color(255, 255, 255, 255)
                .uv(0f, 1f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, 1f, 0f)
                .endVertex();
        frontVc.vertex(mat, halfW, eps, halfH)
                .color(255, 255, 255, 255)
                .uv(1f, 1f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, 1f, 0f)
                .endVertex();
        frontVc.vertex(mat, halfW, eps, -halfH)
                .color(255, 255, 255, 255)
                .uv(1f, 0f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, 1f, 0f)
                .endVertex();

        // Bottom (-Y) face (reversed winding so outward normal faces -Y)
        VertexConsumer backVc = bufferSource.getBuffer(RenderType.entityCutout(backTex));
        backVc.vertex(mat, halfW, -eps, -halfH)
                .color(255, 255, 255, 255)
                .uv(0f, 0f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, -1f, 0f)
                .endVertex();
        backVc.vertex(mat, halfW, -eps, halfH)
                .color(255, 255, 255, 255)
                .uv(0f, 1f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, -1f, 0f)
                .endVertex();
        backVc.vertex(mat, -halfW, -eps, halfH)
                .color(255, 255, 255, 255)
                .uv(1f, 1f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, -1f, 0f)
                .endVertex();
        backVc.vertex(mat, -halfW, -eps, -halfH)
                .color(255, 255, 255, 255)
                .uv(1f, 0f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(norm, 0f, -1f, 0f)
                .endVertex();
    }

    private static void pruneStaleStatesIfNeeded(long nowNs) {
        if (nowNs - lastPruneNs < 10_000_000_000L) {
            return;
        }
        lastPruneNs = nowNs;
        TABLE_STATES.values().removeIf(s -> (nowNs - s.lastRenderNs) > 30_000_000_000L);
    }

    // -------------------------------------------------------------------------
    // Per-Table Client Visual & Flying-Card State Machine
    // -------------------------------------------------------------------------

    private static final class FlyingCard {
        final boolean isPlayCard;
        @Nullable final StarlampCard card;
        @Nullable final CardColor wildColor;
        final float durationSec;
        final float startX;
        final float startY;
        final float startZ;
        final float endX;
        final float endY;
        final float endZ;
        final float arcHeight;
        final float startYawDeg;
        final float endYawDeg;
        final float startPitchDeg;
        final float endPitchDeg;
        final float midRollDeg;
        final float startScale;
        final float endScale;
        float ageSec;

        FlyingCard(
                boolean isPlayCard,
                @Nullable StarlampCard card,
                @Nullable CardColor wildColor,
                float durationSec,
                float startX,
                float startY,
                float startZ,
                float endX,
                float endY,
                float endZ,
                float arcHeight,
                float startYawDeg,
                float endYawDeg,
                float startPitchDeg,
                float endPitchDeg,
                float midRollDeg,
                float startScale,
                float endScale) {
            this.isPlayCard = isPlayCard;
            this.card = card;
            this.wildColor = wildColor;
            this.durationSec = durationSec;
            this.startX = startX;
            this.startY = startY;
            this.startZ = startZ;
            this.endX = endX;
            this.endY = endY;
            this.endZ = endZ;
            this.arcHeight = arcHeight;
            this.startYawDeg = startYawDeg;
            this.endYawDeg = endYawDeg;
            this.startPitchDeg = startPitchDeg;
            this.endPitchDeg = endPitchDeg;
            this.midRollDeg = midRollDeg;
            this.startScale = startScale;
            this.endScale = endScale;
        }
    }

    private static final class TableVisualState {
        long lastRenderNs;
        float elapsedSec;
        int lastSeenSeq = -1;
        @Nullable StarlampCard settledTopCard;
        @Nullable CardColor settledTopWild;

        final float[] headYaw = new float[StarlampMatchEngine.MAX_SEATS];
        final float[] headPitch = new float[StarlampMatchEngine.MAX_SEATS];
        final float[] turnLean = new float[StarlampMatchEngine.MAX_SEATS];
        final float[] playSwingTimer = new float[StarlampMatchEngine.MAX_SEATS];
        final float[] drawReachTimer = new float[StarlampMatchEngine.MAX_SEATS];
        final List<FlyingCard> flights = new ArrayList<>();

        TableVisualState(long nowNs) {
            this.lastRenderNs = nowNs;
        }

        float advanceTime(long nowNs) {
            float dt = (nowNs - lastRenderNs) * 1.0e-9f;
            lastRenderNs = nowNs;
            dt = Mth.clamp(dt, 0.0001f, 0.05f);
            elapsedSec += dt;
            return dt;
        }

        boolean hasActivePlayFlight() {
            for (FlyingCard f : flights) {
                if (f.isPlayCard && f.ageSec < f.durationSec * 0.92f) {
                    return true;
                }
            }
            return false;
        }

        void pollActions(
                StarlampCardTableBlockEntity be,
                float facingDeg,
                int discardLayers,
                boolean viewerThrow,
                int hiddenSeat) {
            int seq = be.getClientLastActionSeq();
            if (lastSeenSeq < 0) {
                lastSeenSeq = seq;
                settledTopCard = be.getClientTopDiscard();
                settledTopWild = be.getClientTopWildColor();
                return;
            }
            if (seq == lastSeenSeq) {
                if (!viewerThrow && !hasActivePlayFlight()) {
                    settledTopCard = be.getClientTopDiscard();
                    settledTopWild = be.getClientTopWildColor();
                }
                return;
            }

            lastSeenSeq = seq;
            int type = be.getClientLastActionType();
            int seat = be.getClientLastActionSeat();
            StarlampCard actionCard = be.getClientLastActionCard();

            // The local cursor already carries this face down to the felt. Other views
            // retain the full 3D throw and never see another player's hand.
            boolean play = type == ACTION_PLAY_CARD || type == ACTION_WIN;
            if (play && viewerThrow) return;
            if (play && seat >= 0 && seat == hiddenSeat) {
                // A slow reply may arrive after the local throw has landed.
                // Install the acknowledged face without starting a second flight.
                settledTopCard = be.getClientTopDiscard();
                settledTopWild = be.getClientTopWildColor();
                return;
            }
            if (play && seat >= 0 && seat < StarlampMatchEngine.MAX_SEATS) {
                playSwingTimer[seat] = PLAY_SWING_SEC;
                boolean isAi = be.isClientSeatAi(seat);
                float startR = isAi ? 0.84f : 0.76f;
                float startX = 0.5f + seatDirX(seat) * startR;
                float startY = isAi ? 0.94f : (TABLE_TOP_Y + 0.14f);
                float startZ = 0.5f + seatDirZ(seat) * startR;
                float endY = TABLE_TOP_Y + discardLayers * 0.0045f + 0.008f;
                StarlampCard flyCard = actionCard != null ? actionCard : be.getClientTopDiscard();

                flights.add(
                        new FlyingCard(
                                true,
                                flyCard,
                                be.getClientTopWildColor(),
                                PLAY_FLIGHT_SEC,
                                startX,
                                startY,
                                startZ,
                                0.5f,
                                endY,
                                0.5f,
                                0.28f,
                                seatFacingInwardRotY(seat),
                                facingDeg,
                                78.0f,
                                0.0f,
                                (seat % 2 == 0 ? 14.0f : -14.0f),
                                0.48f,
                                1.0f));
            } else if (type == ACTION_DRAW_CARD
                    && seat != hiddenSeat
                    && seat >= 0
                    && seat < StarlampMatchEngine.MAX_SEATS) {
                drawReachTimer[seat] = DRAW_REACH_SEC;
                boolean isAi = be.isClientSeatAi(seat);
                float endR = isAi ? 0.84f : 0.76f;
                float endX = 0.5f + seatDirX(seat) * endR;
                float endY = isAi ? 0.91f : (TABLE_TOP_Y + 0.11f);
                float endZ = 0.5f + seatDirZ(seat) * endR;

                flights.add(
                        new FlyingCard(
                                false,
                                null,
                                null,
                                DRAW_FLIGHT_SEC,
                                DRAW_TRAY_X,
                                DRAW_TRAY_Y,
                                DRAW_TRAY_Z,
                                endX,
                                endY,
                                endZ,
                                0.22f,
                                DRAW_TRAY_YAW_DEG,
                                seatFacingInwardRotY(seat),
                                0.0f,
                                82.0f,
                                -12.0f,
                                0.62f,
                                0.44f));
            } else {
                settledTopCard = be.getClientTopDiscard();
                settledTopWild = be.getClientTopWildColor();
            }
        }

        void updateAnimations(
                StarlampCardTableBlockEntity be, MatchPhase phase, int activeSeat, float dt) {
            float smoothHead = 1.0f - (float) Math.exp(-6.5f * dt);
            float smoothLean = 1.0f - (float) Math.exp(-5.5f * dt);

            for (int i = 0; i < StarlampMatchEngine.MAX_SEATS; i++) {
                if (playSwingTimer[i] > 0.0f) {
                    playSwingTimer[i] = Math.max(0.0f, playSwingTimer[i] - dt);
                }
                if (drawReachTimer[i] > 0.0f) {
                    drawReachTimer[i] = Math.max(0.0f, drawReachTimer[i] - dt);
                }

                float targetYaw = 0.0f;
                float targetPitch = 5.0f;
                float targetLean = 0.0f;

                if (phase == MatchPhase.LOBBY) {
                    // Gently look around the cozy winter table while waiting for match start
                    targetYaw = Mth.sin(elapsedSec * 0.75f + i * 2.1f) * 18.0f;
                    targetPitch = 4.0f + Mth.cos(elapsedSec * 0.55f + i) * 3.0f;
                } else if (phase == MatchPhase.FINISHED) {
                    targetYaw = Mth.sin(elapsedSec * 1.4f + i * 1.3f) * 14.0f;
                    targetPitch = -2.0f;
                } else if (activeSeat >= 0 && activeSeat < StarlampMatchEngine.MAX_SEATS) {
                    int rel = Math.floorMod(activeSeat - i, StarlampMatchEngine.MAX_SEATS);
                    switch (rel) {
                        case 0 -> {
                            // Own turn: focus intently on the center cards & lean forward
                            targetYaw = Mth.sin(elapsedSec * 1.8f + i) * 4.5f;
                            targetPitch = 11.0f;
                            targetLean = 1.0f;
                        }
                        case 1 -> {
                            // Active player is clockwise to our left (+X)
                            targetYaw = 30.0f;
                            targetPitch = 4.0f;
                        }
                        case 2 -> {
                            // Active player is directly across the table
                            targetYaw = 0.0f;
                            targetPitch = 2.0f;
                        }
                        default -> {
                            // Active player is counter-clockwise to our right (-X)
                            targetYaw = -30.0f;
                            targetPitch = 4.0f;
                        }
                    }
                }

                headYaw[i] += (targetYaw - headYaw[i]) * smoothHead;
                headPitch[i] += (targetPitch - headPitch[i]) * smoothHead;
                turnLean[i] += (targetLean - turnLean[i]) * smoothLean;
            }

            // Advance active flying cards and settle discard top once a PLAY_CARD lands
            Iterator<FlyingCard> it = flights.iterator();
            while (it.hasNext()) {
                FlyingCard f = it.next();
                f.ageSec += dt;
                if (f.ageSec >= f.durationSec) {
                    if (f.isPlayCard) {
                        settledTopCard = be.getClientTopDiscard();
                        settledTopWild = be.getClientTopWildColor();
                    }
                    it.remove();
                }
            }
        }
    }
}

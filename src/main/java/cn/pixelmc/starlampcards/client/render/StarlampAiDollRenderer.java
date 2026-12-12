/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.render;

import cn.pixelmc.starlampcards.StarlampCardsMod;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Clean vanilla-Minecraft 16x-pixel-art 3D seated animal doll renderer for the 4 Winter-Station AI
 * companions:
 *
 * <ul>
 *   <li>0 = 雪鸮 (Snowy Owl)
 *   <li>1 = 灰狐 (Silver Fox)
 *   <li>2 = 松鼠 (Chestnut Squirrel)
 *   <li>3 = 银鹿 (Frost Deer)
 * </ul>
 *
 * <p>Enforces strict 1:1 Minecraft 16x pixel density (1 texel = 1/16 block) with clean, calm color
 * blocks and zero speckle noise so each AI companion blends naturally with the vanilla oak chair
 * and card table.
 */
public final class StarlampAiDollRenderer {
    private static final int ATLAS = 32;
    private static final float INV_ATLAS = 1.0f / ATLAS;
    private static final float PX = 1.0f / 16.0f;

    private static final ResourceLocation[] VARIANT_TEXTURES = new ResourceLocation[4];

    private StarlampAiDollRenderer() {}

    /** Per-frame interpolated animation parameters passed from the table renderer. */
    public record DollAnimPose(
            float timeSec,
            int seatIndex,
            float headYawDeg,
            float headPitchDeg,
            float turnLean,
            float playSwingProgress,
            float drawReachProgress,
            boolean victorious) {}

    /**
     * Renders one seated AI companion in local chair coordinates: origin (0, 0, 0) rests flush on
     * the chair cushion top (Y = 8.5/16), +Z faces inward toward table center, +Y is up.
     */
    public static void renderDoll(
            int variant,
            DollAnimPose anim,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight) {
        int v = Math.floorMod(variant, 4);
        ResourceLocation tex = getVariantTexture(v);
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(tex));

        float phase = anim.timeSec() * 2.0f + anim.seatIndex() * 1.57f;
        float breathY = Mth.sin(phase) * 0.10f;
        float tailWag = Mth.sin(anim.timeSec() * 2.8f + anim.seatIndex() * 1.9f) * 5.0f;

        float winHopPx = 0.0f;
        float winCheerArmDeg = 0.0f;
        if (anim.victorious()) {
            float bounce = Math.abs(Mth.sin(anim.timeSec() * 6.4f + anim.seatIndex()));
            winHopPx = bounce * 2.0f;
            winCheerArmDeg = -42.0f - bounce * 34.0f;
        }

        float playSwingDeg = 0.0f;
        float playLeanExtra = 0.0f;
        if (anim.playSwingProgress() > 0.0f && anim.playSwingProgress() < 1.0f) {
            float p = anim.playSwingProgress();
            float curve =
                    p < 0.34f
                            ? Mth.sin((p / 0.34f) * (Mth.PI * 0.5f))
                            : Mth.cos(((p - 0.34f) / 0.66f) * (Mth.PI * 0.5f));
            playSwingDeg = -52.0f * curve;
            playLeanExtra = 6.5f * curve;
        }

        float drawReachDeg = 0.0f;
        if (anim.drawReachProgress() > 0.0f && anim.drawReachProgress() < 1.0f) {
            drawReachDeg = -24.0f * Mth.sin(anim.drawReachProgress() * Mth.PI);
        }

        poseStack.pushPose();
        poseStack.translate(0.0, winHopPx * PX, 0.0);

        // 1. Simple seated feet / legs anchored on the sky-blue cushion
        if (v == 0) {
            // Owl perched orange feet (2x1x3 each)
            drawSolidBox(poseStack, vc, -2.5f, 0f, 1.0f, -0.5f, 1f, 4.0f, 16, 16, packedLight);
            drawSolidBox(poseStack, vc, 0.5f, 0f, 1.0f, 2.5f, 1f, 4.0f, 16, 16, packedLight);
        } else {
            // Seated legs (2x2x4 each) with clean dark paw tips on front
            drawSolidBox(poseStack, vc, -2.5f, 0f, 0.0f, -0.5f, 2f, 4.0f, 0, 12, packedLight);
            drawSolidBox(poseStack, vc, 0.5f, 0f, 0.0f, 2.5f, 2f, 4.0f, 0, 12, packedLight);
        }

        // 2. Upper body pivot at hips (y = 2u)
        poseStack.pushPose();
        poseStack.translate(0.0, 2.0f * PX, 0.0);
        float torsoLeanDeg = anim.turnLean() * 9.5f + playLeanExtra + Mth.sin(phase) * 0.8f;
        poseStack.mulPose(Axis.XP.rotationDegrees(torsoLeanDeg));
        poseStack.translate(0.0, (-2.0f + breathY) * PX, 0.0);

        // Clean blocky torso: 6 x 6 x 4 (strict 1:1 16x UV: chest front at 8,12; body coat at 0,12)
        drawFaceMappedBox(
                poseStack, vc, -3f, 1f, -2f, 3f, 7f, 2f, 8, 12, 0, 12, 0, 12, packedLight);

        // Clean knitted winter scarf collar: 7 x 2 x 5 (scarf tile at 0,20)
        drawSolidBox(poseStack, vc, -3.5f, 6.5f, -2.5f, 3.5f, 8.5f, 2.5f, 0, 20, packedLight);
        // Single simple hanging scarf tab on front-left chest: 2 x 3 x 1
        drawSolidBox(poseStack, vc, 1.0f, 4.0f, 2.0f, 3.0f, 7.0f, 3.0f, 0, 20, packedLight);

        // Species tail (simple 1-2 cube vanilla silhouette, completely clear of backrest)
        renderSimpleTail(v, tailWag, poseStack, vc, packedLight);

        // Arms / Wings (simple 2x5x2 or 1x5x3 blocks)
        renderSimpleArms(
                v,
                phase,
                playSwingDeg,
                drawReachDeg,
                winCheerArmDeg,
                anim.victorious(),
                poseStack,
                vc,
                packedLight);

        // 3. Head pivot at neck top (y = 8.5u)
        poseStack.pushPose();
        poseStack.translate(0.0, 8.5f * PX, 0.0);
        float headPitch = anim.headPitchDeg() - torsoLeanDeg * 0.4f;
        poseStack.mulPose(Axis.YP.rotationDegrees(anim.headYawDeg()));
        poseStack.mulPose(Axis.XP.rotationDegrees(headPitch));
        renderSimpleHead(v, poseStack, vc, packedLight);
        poseStack.popPose();

        poseStack.popPose();
        poseStack.popPose();
    }

    private static void renderSimpleArms(
            int v,
            float phase,
            float playSwingDeg,
            float drawReachDeg,
            float winCheerArmDeg,
            boolean victorious,
            PoseStack poseStack,
            VertexConsumer vc,
            int packedLight) {
        float basePitch = victorious ? winCheerArmDeg : (-34.0f + drawReachDeg);
        float rightPitch = basePitch + playSwingDeg;
        float leftPitch = basePitch + (victorious ? 0f : playSwingDeg * 0.2f);
        float armW = (v == 0) ? 1.5f : 2.0f;
        float armD = (v == 0) ? 3.0f : 2.0f;
        int uvU = (v == 0) ? 24 : 0;
        int uvV = (v == 0) ? 12 : 12;

        // Right arm/wing (-X side in chair coords)
        poseStack.pushPose();
        poseStack.translate(-3.0f * PX, 6.5f * PX, 0.0);
        poseStack.mulPose(Axis.XP.rotationDegrees(rightPitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(victorious ? 22f : (6f + Mth.sin(phase) * 1.5f)));
        drawSolidBox(
                poseStack,
                vc,
                -armW,
                -4.5f,
                -armD * 0.5f,
                0f,
                0.5f,
                armD * 0.5f,
                uvU,
                uvV,
                packedLight);
        poseStack.popPose();

        // Left arm/wing (+X side in chair coords)
        poseStack.pushPose();
        poseStack.translate(3.0f * PX, 6.5f * PX, 0.0);
        poseStack.mulPose(Axis.XP.rotationDegrees(leftPitch));
        poseStack.mulPose(
                Axis.ZP.rotationDegrees(victorious ? -22f : (-6f - Mth.sin(phase) * 1.5f)));
        drawSolidBox(
                poseStack,
                vc,
                0f,
                -4.5f,
                -armD * 0.5f,
                armW,
                0.5f,
                armD * 0.5f,
                uvU,
                uvV,
                packedLight);
        poseStack.popPose();
    }

    private static void renderSimpleTail(
            int v, float wagDeg, PoseStack poseStack, VertexConsumer vc, int packedLight) {
        if (v == 0) {
            // Owl: neat short 3x1x2 tail feather tuft
            drawSolidBox(poseStack, vc, -1.5f, 1.5f, -3.5f, 1.5f, 2.5f, -1.8f, 24, 12, packedLight);
        } else if (v == 1) {
            // Silver fox: clean bushy side-swept tail (2x2x4 + 2x2x2 cream tip)
            poseStack.pushPose();
            poseStack.translate(2.5f * PX, 2.0f * PX, -1.0f * PX);
            poseStack.mulPose(Axis.YP.rotationDegrees(32f + wagDeg));
            drawSolidBox(poseStack, vc, -1f, -1f, -1f, 1f, 1f, 3f, 0, 12, packedLight);
            drawSolidBox(poseStack, vc, -1f, -1f, 3f, 1f, 1f, 5f, 8, 12, packedLight);
            poseStack.popPose();
        } else if (v == 2) {
            // Squirrel: iconic clean blocky curled tail tucked slightly right
            poseStack.pushPose();
            poseStack.translate(2.2f * PX, 2.0f * PX, -1.8f * PX);
            poseStack.mulPose(Axis.YP.rotationDegrees(18f + wagDeg * 0.7f));
            drawSolidBox(poseStack, vc, -1f, 0f, -2f, 1f, 5f, 0f, 0, 12, packedLight);
            drawSolidBox(poseStack, vc, -1f, 5f, -1f, 1f, 7f, 1f, 24, 12, packedLight);
            poseStack.popPose();
        } else {
            // Frost deer: cute 2x2x1 cream puff tail
            drawSolidBox(poseStack, vc, -1f, 2f, -3f, 1f, 4f, -2f, 8, 12, packedLight);
        }
    }

    private static void renderSimpleHead(
            int v, PoseStack poseStack, VertexConsumer vc, int packedLight) {
        // Strict 6x6x6 cubic vanilla head mapped 1:1 to 6x6 face at (0,0) and 6x6 coat at (8,0) /
        // crown at (16,0)
        drawFaceMappedBox(poseStack, vc, -3f, 0f, -3f, 3f, 6f, 3f, 0, 0, 16, 0, 8, 0, packedLight);

        switch (v) {
            case 0 -> {
                // Snowy Owl: neat 2x1x1 warm orange beak + two tiny 1x1x1 ear tufts
                drawSolidBox(poseStack, vc, -1f, 1.5f, 3f, 1f, 2.5f, 4f, 16, 16, packedLight);
                drawSolidBox(poseStack, vc, -3f, 6f, 0f, -2f, 7f, 1f, 16, 0, packedLight);
                drawSolidBox(poseStack, vc, 2f, 6f, 0f, 3f, 7f, 1f, 16, 0, packedLight);
            }
            case 1 -> {
                // Silver Fox: clean 2x2x1 pointed ears + 4x2x2 cream snout with dark nose tip
                drawSolidBox(poseStack, vc, -3f, 6f, -0.5f, -1f, 8f, 0.5f, 24, 0, packedLight);
                drawSolidBox(poseStack, vc, 1f, 6f, -0.5f, 3f, 8f, 0.5f, 24, 0, packedLight);
                drawFaceMappedBox(
                        poseStack,
                        vc,
                        -2f,
                        0.5f,
                        3f,
                        2f,
                        2.5f,
                        5f,
                        24,
                        20,
                        8,
                        12,
                        8,
                        12,
                        packedLight);
            }
            case 2 -> {
                // Chestnut Squirrel: neat 2x2x1 round ears + small 2x1x1 nose bump
                drawSolidBox(poseStack, vc, -3f, 6f, -0.5f, -1f, 8f, 0.5f, 24, 0, packedLight);
                drawSolidBox(poseStack, vc, 1f, 6f, -0.5f, 3f, 8f, 0.5f, 24, 0, packedLight);
                drawSolidBox(poseStack, vc, -1f, 1f, 3f, 1f, 2f, 3.8f, 8, 12, packedLight);
            }
            default -> {
                // Frost Deer: neat 2x1x1 side ears + clean 1x3x1 antlers with 1x1 branch + 3x2x1.5
                // cream muzzle
                drawSolidBox(poseStack, vc, -4f, 4f, -0.5f, -3f, 5f, 0.5f, 8, 0, packedLight);
                drawSolidBox(poseStack, vc, 3f, 4f, -0.5f, 4f, 5f, 0.5f, 8, 0, packedLight);
                // Left & right antlers (strict 1u vanilla sticks!)
                drawSolidBox(poseStack, vc, -2f, 6f, -0.5f, -1f, 9f, 0.5f, 24, 0, packedLight);
                drawSolidBox(poseStack, vc, -3f, 7f, -0.5f, -2f, 8f, 0.5f, 24, 0, packedLight);
                drawSolidBox(poseStack, vc, 1f, 6f, -0.5f, 2f, 9f, 0.5f, 24, 0, packedLight);
                drawSolidBox(poseStack, vc, 2f, 7f, -0.5f, 3f, 8f, 0.5f, 24, 0, packedLight);
                drawFaceMappedBox(
                        poseStack,
                        vc,
                        -1.5f,
                        0.5f,
                        3f,
                        1.5f,
                        2.5f,
                        4.5f,
                        24,
                        20,
                        8,
                        12,
                        8,
                        12,
                        packedLight);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Strict 1:1 Pixel-Density Voxel Geometry Builder
    // -------------------------------------------------------------------------

    private static void drawSolidBox(
            PoseStack poseStack,
            VertexConsumer vc,
            float x0,
            float y0,
            float z0,
            float x1,
            float y1,
            float z1,
            int u,
            int v,
            int packedLight) {
        drawFaceMappedBox(poseStack, vc, x0, y0, z0, x1, y1, z1, u, v, u, v, u, v, packedLight);
    }

    /**
     * Draws an axis-aligned box where every face samples EXACTLY (faceWidthPx x faceHeightPx)
     * texels from the 32x32 atlas, guaranteeing 100% uniform vanilla 16x pixel density.
     */
    private static void drawFaceMappedBox(
            PoseStack poseStack,
            VertexConsumer vc,
            float x0,
            float y0,
            float z0,
            float x1,
            float y1,
            float z1,
            int frontU,
            int frontV,
            int topU,
            int topV,
            int sideU,
            int sideV,
            int packedLight) {
        float wPx = Math.max(1f, Math.min(8f, Math.round(x1 - x0)));
        float hPx = Math.max(1f, Math.min(8f, Math.round(y1 - y0)));
        float dPx = Math.max(1f, Math.min(8f, Math.round(z1 - z0)));

        float ax0 = x0 * PX, ay0 = y0 * PX, az0 = z0 * PX;
        float ax1 = x1 * PX, ay1 = y1 * PX, az1 = z1 * PX;
        PoseStack.Pose pose = poseStack.last();
        Matrix4f m = pose.pose();
        Matrix3f n = pose.normal();

        // +Z Front (facing table center)
        quad(
                vc,
                m,
                n,
                ax0,
                ay1,
                az1,
                ax0,
                ay0,
                az1,
                ax1,
                ay0,
                az1,
                ax1,
                ay1,
                az1,
                frontU,
                frontV,
                wPx,
                hPx,
                0,
                0,
                1,
                packedLight);
        // -Z Back
        quad(
                vc,
                m,
                n,
                ax1,
                ay1,
                az0,
                ax1,
                ay0,
                az0,
                ax0,
                ay0,
                az0,
                ax0,
                ay1,
                az0,
                sideU,
                sideV,
                wPx,
                hPx,
                0,
                0,
                -1,
                packedLight);
        // +Y Top
        quad(
                vc,
                m,
                n,
                ax0,
                ay1,
                az0,
                ax0,
                ay1,
                az1,
                ax1,
                ay1,
                az1,
                ax1,
                ay1,
                az0,
                topU,
                topV,
                wPx,
                dPx,
                0,
                1,
                0,
                packedLight);
        // -Y Bottom
        quad(
                vc,
                m,
                n,
                ax0,
                ay0,
                az1,
                ax0,
                ay0,
                az0,
                ax1,
                ay0,
                az0,
                ax1,
                ay0,
                az1,
                sideU,
                sideV,
                wPx,
                dPx,
                0,
                -1,
                0,
                packedLight);
        // -X Right side
        quad(
                vc,
                m,
                n,
                ax0,
                ay1,
                az0,
                ax0,
                ay0,
                az0,
                ax0,
                ay0,
                az1,
                ax0,
                ay1,
                az1,
                sideU,
                sideV,
                dPx,
                hPx,
                -1,
                0,
                0,
                packedLight);
        // +X Left side
        quad(
                vc,
                m,
                n,
                ax1,
                ay1,
                az1,
                ax1,
                ay0,
                az1,
                ax1,
                ay0,
                az0,
                ax1,
                ay1,
                az0,
                sideU,
                sideV,
                dPx,
                hPx,
                1,
                0,
                0,
                packedLight);
    }

    private static void quad(
            VertexConsumer vc,
            Matrix4f m,
            Matrix3f n,
            float x0,
            float y0,
            float z0,
            float x1,
            float y1,
            float z1,
            float x2,
            float y2,
            float z2,
            float x3,
            float y3,
            float z3,
            int uPx,
            int vPx,
            float wPx,
            float hPx,
            float nx,
            float ny,
            float nz,
            int light) {
        float u0 = uPx * INV_ATLAS;
        float v0 = vPx * INV_ATLAS;
        float u1 = (uPx + wPx) * INV_ATLAS;
        float v1 = (vPx + hPx) * INV_ATLAS;
        vc.vertex(m, x0, y0, z0)
                .color(255, 255, 255, 255)
                .uv(u0, v0)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(n, nx, ny, nz)
                .endVertex();
        vc.vertex(m, x1, y1, z1)
                .color(255, 255, 255, 255)
                .uv(u0, v1)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(n, nx, ny, nz)
                .endVertex();
        vc.vertex(m, x2, y2, z2)
                .color(255, 255, 255, 255)
                .uv(u1, v1)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(n, nx, ny, nz)
                .endVertex();
        vc.vertex(m, x3, y3, z3)
                .color(255, 255, 255, 255)
                .uv(u1, v0)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(n, nx, ny, nz)
                .endVertex();
    }

    // -------------------------------------------------------------------------
    // Clean 32x32 Vanilla-Style 16x Atlas Generator (Zero Random Noise!)
    // Layout:
    //   (0,0..6,6)   = 6x6 Head Front Face (clean vanilla eyes/cheeks)
    //   (8,0..16,8)  = 8x8 Head Coat Side/Back (flat + 1px gentle lower shade)
    //   (16,0..24,8) = 8x8 Head Crown Top
    //   (24,0..32,8) = 8x8 Ears / Antlers
    //   (0,12..8,20) = 8x8 Body Coat (clean flat + subtle hem shade)
    //   (8,12..16,20)= 8x8 Chest Front (clean cream belly inset)
    //   (16,16..24,24)= 8x8 Accent (Owl beak/feet)
    //   (24,12..32,20)= 8x8 Wing / Tail tip
    //   (0,20..12,28)= 12x8 Winter Scarf (clean solid + 1px knit trim)
    //   (24,20..30,24)= 6x4 Muzzle Front (clean cream + centered nose pixel)
    // -------------------------------------------------------------------------

    private static ResourceLocation getVariantTexture(int variant) {
        if (VARIANT_TEXTURES[variant] != null) {
            return VARIANT_TEXTURES[variant];
        }
        NativeImage img = buildCleanAtlas(variant);
        DynamicTexture dyn = new DynamicTexture(img);
        ResourceLocation loc =
                new ResourceLocation(StarlampCardsMod.MOD_ID, "dynamic/ai_doll_clean_" + variant);
        Minecraft.getInstance().getTextureManager().register(loc, dyn);
        VARIANT_TEXTURES[variant] = loc;
        return loc;
    }

    private static NativeImage buildCleanAtlas(int variant) {
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, ATLAS, ATLAS, false);
        switch (variant) {
            case 0 -> paintOwlAtlas(img);
            case 1 -> paintFoxAtlas(img);
            case 2 -> paintSquirrelAtlas(img);
            default -> paintDeerAtlas(img);
        }
        return img;
    }

    private static void paintOwlAtlas(NativeImage img) {
        int white = 0xFFEBF0F5;
        int whiteShade = 0xFFD9E2EC;
        int crown = 0xFF9FB0C4;
        int cream = 0xFFF7F4EC;
        int eye = 0xFF222D42;
        int goldEye = 0xFFE8BA4A;
        int orange = 0xFFD98E38;
        int scarf = 0xFFB84642;
        int scarfTrim = 0xFFE3C27A;
        int wing = 0xFFC5D0DE;

        // Head coat & crown
        fillRect(img, 0, 0, 6, 6, white);
        fillRect(img, 0, 0, 6, 1, crown); // neat soft brow band
        setPx(img, 1, 2, eye);
        setPx(img, 1, 3, goldEye);
        setPx(img, 4, 2, eye);
        setPx(img, 4, 3, goldEye);

        fillRect(img, 8, 0, 8, 8, white);
        fillRect(img, 8, 5, 8, 1, whiteShade);
        fillRect(img, 16, 0, 8, 8, crown);
        fillRect(img, 24, 0, 8, 8, crown);

        // Body & clean cream chest
        fillRect(img, 0, 12, 8, 8, white);
        fillRect(img, 0, 17, 8, 1, whiteShade);
        fillRect(img, 8, 12, 8, 8, white);
        fillRect(img, 9, 13, 4, 4, cream);

        // Beak / feet, wings, scarf
        fillRect(img, 16, 16, 8, 8, orange);
        fillRect(img, 24, 12, 8, 8, wing);
        fillRect(img, 24, 16, 8, 2, whiteShade);
        fillRect(img, 0, 20, 12, 8, scarf);
        fillRect(img, 0, 21, 12, 1, scarfTrim);
    }

    private static void paintFoxAtlas(NativeImage img) {
        int grey = 0xFF8C97A6;
        int greyShade = 0xFF768292;
        int earDark = 0xFF4C5766;
        int cream = 0xFFF3EDE2;
        int eye = 0xFF1F2633;
        int scarf = 0xFF3E76B2;
        int scarfTrim = 0xFFA6D2F0;

        // 6x6 face
        fillRect(img, 0, 0, 6, 6, grey);
        fillRect(img, 0, 4, 6, 2, cream); // clean cream lower cheeks
        setPx(img, 1, 3, eye);
        setPx(img, 4, 3, eye);

        fillRect(img, 8, 0, 8, 8, grey);
        fillRect(img, 8, 5, 8, 1, greyShade);
        fillRect(img, 16, 0, 8, 8, grey);
        fillRect(img, 24, 0, 8, 8, grey);
        fillRect(img, 24, 0, 8, 1, earDark); // crisp dark ear tip

        // Body & cream belly
        fillRect(img, 0, 12, 8, 8, grey);
        fillRect(img, 0, 17, 8, 1, greyShade);
        fillRect(img, 8, 12, 8, 8, cream);
        fillRect(img, 8, 12, 1, 8, grey);
        fillRect(img, 13, 12, 3, 8, grey);

        // Snout (4x2 at 24,20) with crisp centered dark nose
        fillRect(img, 24, 20, 6, 4, cream);
        setPx(img, 25, 20, eye);
        setPx(img, 26, 20, eye);

        // Scarf
        fillRect(img, 0, 20, 12, 8, scarf);
        fillRect(img, 0, 21, 12, 1, scarfTrim);
    }

    private static void paintSquirrelAtlas(NativeImage img) {
        int fur = 0xFFBD7444;
        int furShade = 0xFFA25E34;
        int ear = 0xFF94522C;
        int cream = 0xFFF4E4CE;
        int eye = 0xFF231C18;
        int scarf = 0xFF3B8260;
        int scarfTrim = 0xFF9CD4B6;

        // 6x6 face
        fillRect(img, 0, 0, 6, 6, fur);
        fillRect(img, 0, 4, 6, 2, cream); // cute chubby cream cheeks
        setPx(img, 1, 3, eye);
        setPx(img, 4, 3, eye);
        setPx(img, 2, 4, furShade);
        setPx(img, 3, 4, furShade);

        fillRect(img, 8, 0, 8, 8, fur);
        fillRect(img, 8, 5, 8, 1, furShade);
        fillRect(img, 16, 0, 8, 8, fur);
        fillRect(img, 24, 0, 8, 8, ear);

        // Body & cream belly
        fillRect(img, 0, 12, 8, 8, fur);
        fillRect(img, 0, 17, 8, 1, furShade);
        fillRect(img, 8, 12, 8, 8, cream);
        fillRect(img, 8, 12, 1, 8, fur);
        fillRect(img, 13, 12, 3, 8, fur);
        fillRect(img, 24, 12, 8, 8, cream); // fluffy tail tip

        // Scarf
        fillRect(img, 0, 20, 12, 8, scarf);
        fillRect(img, 0, 21, 12, 1, scarfTrim);
    }

    private static void paintDeerAtlas(NativeImage img) {
        int fawn = 0xFFB5A798;
        int fawnShade = 0xFF9C8E80;
        int antler = 0xFF6B533E;
        int cream = 0xFFF4EFE6;
        int eye = 0xFF222836;
        int nose = 0xFF8C463B;
        int scarf = 0xFFCC8E32;
        int scarfTrim = 0xFFF2D48A;

        // 6x6 face
        fillRect(img, 0, 0, 6, 6, fawn);
        setPx(img, 2, 1, cream); // tiny forehead star
        setPx(img, 3, 1, cream);
        setPx(img, 1, 3, eye);
        setPx(img, 4, 3, eye);

        fillRect(img, 8, 0, 8, 8, fawn);
        fillRect(img, 8, 5, 8, 1, fawnShade);
        fillRect(img, 16, 0, 8, 8, fawn);
        fillRect(img, 24, 0, 8, 8, antler);

        // Body & cream chest
        fillRect(img, 0, 12, 8, 8, fawn);
        fillRect(img, 0, 17, 8, 1, fawnShade);
        fillRect(img, 8, 12, 8, 8, cream);
        fillRect(img, 8, 12, 1, 8, fawn);
        fillRect(img, 13, 12, 3, 8, fawn);

        // Clean muzzle (3x2 at 24,20) with warm berry-brown nose pixel
        fillRect(img, 24, 20, 6, 4, cream);
        setPx(img, 25, 20, nose);

        // Scarf
        fillRect(img, 0, 20, 12, 8, scarf);
        fillRect(img, 0, 21, 12, 1, scarfTrim);
    }

    private static void fillRect(NativeImage img, int x0, int y0, int w, int h, int argb) {
        int abgr = argbToAbgr(argb);
        for (int y = y0; y < Math.min(ATLAS, y0 + h); y++) {
            for (int x = x0; x < Math.min(ATLAS, x0 + w); x++) {
                img.setPixelRGBA(x, y, abgr);
            }
        }
    }

    private static void setPx(NativeImage img, int x, int y, int argb) {
        if (x >= 0 && x < ATLAS && y >= 0 && y < ATLAS) {
            img.setPixelRGBA(x, y, argbToAbgr(argb));
        }
    }

    private static int argbToAbgr(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return (a << 24) | (b << 16) | (g << 8) | r;
    }
}

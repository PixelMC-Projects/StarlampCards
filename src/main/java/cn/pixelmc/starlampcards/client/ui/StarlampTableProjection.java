/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import org.joml.Matrix4fc;
import org.joml.Vector4f;

/**
 * Normalized endpoints for the hand-off between the real tabletop and the HUD. Derived from
 * the same block render pass, including the player's seat and field of view. No framebuffer
 * readback, GL state changes, or references to the world survive the frame.
 */
public final class StarlampTableProjection {
    private final Vector4f point = new Vector4f();
    private float trayX = .715f, trayY = .53f, pileX = .5f, pileY = .45f, pileBottom = .53f;

    public void sample(
            Matrix4fc camera,
            Matrix4fc table,
            float x,
            float y,
            float z,
            float top,
            float nearX,
            float nearZ) {
        if (!project(camera, table, .5f, top, .5f)) return;
        // Ignore unrelated passes (notably shadow maps and reflected views).
        if (Math.abs(point.x - .5f) > .14f || point.y < .17f || point.y > .70f) return;
        pileX = point.x;
        pileY = point.y;
        if (project(camera, table, nearX, top, nearZ)) pileBottom = point.y;
        if (project(camera, table, x, y, z)) {
            trayX = clamp(point.x, .025f, .975f);
            trayY = clamp(point.y, .04f, .96f);
        }
    }

    private boolean project(Matrix4fc camera, Matrix4fc table, float x, float y, float z) {
        point.set(x, y, z, 1).mul(table).mul(camera);
        if (point.w < .001f || !point.isFinite()) return false;
        point.x = .5f + .5f * point.x / point.w;
        point.y = .5f - .5f * point.y / point.w;
        return true;
    }

    public float trayX(int w) {
        return trayX * w;
    }

    public float trayY(int h) {
        return trayY * h;
    }

    public float pileX(int w) {
        return pileX * w;
    }

    public float pileY(int h) {
        return pileY * h;
    }

    public float lampY(int h) {
        return clamp(pileBottom * h + 44, h - 307, h - 267);
    }

    private static float clamp(float f, float lo, float hi) {
        return Math.min(hi, Math.max(lo, f));
    }
}

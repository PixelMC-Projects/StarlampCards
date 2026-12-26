/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import cn.pixelmc.starlampcards.game.StarlampCard;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.FilterMipmap;
import io.github.humbleui.skija.FilterMode;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.MipmapMode;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.types.Rect;

import java.util.HashMap;
import java.util.Map;

/**
 * Only cache the immutable artwork in a fan. Legal tabs, light, tilt, opacity and dragging stay
 * live. Raster snapshots can be shared with both the isolated GPU surface and its CPU fallback.
 * The owner is the screen's drawing context, never the world or a process-global registry.
 */
final class StarlampHandImages implements AutoCloseable {
    static final int W = 104, H = 148;
    private static final int PAD = 2;
    private static final Rect FACE =
            Rect.makeXYWH(-W * .5f - PAD, -H * .5f - PAD, W + 2 * PAD, H + 2 * PAD);
    private static final Rect SHADOW = Rect.makeXYWH(-W * .5f - 36, -H * .5f - 36, W + 72, H + 80);
    private final Map<StarlampCard, Image> faces = new HashMap<>();
    private java.util.List<StarlampCard> preparing;
    private int nextFace;
    private static final Rect SHADOW_SRC = Rect.makeWH(SHADOW.getWidth(), SHADOW.getHeight());
    private Image soft, raised;
    private static final SamplingMode FILTER =
            new FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR);
    private float density = 1.25f;
    private Rect faceSrc = Rect.makeWH(FACE.getWidth() * density, FACE.getHeight() * density);

    void resolution(float pixelScale) {
        float next =
                pixelScale <= 1.05f
                        ? 1.25f
                        : pixelScale <= 1.60f ? 1.75f : pixelScale <= 2.08f ? 2.25f : 3.5f;
        if (density != next) {
            close();
            density = next;
            faceSrc = Rect.makeWH(FACE.getWidth() * density, FACE.getHeight() * density);
        }
    }

    private static Image bakeShadow(StarlampDraw d, boolean hover) {
        try (Surface surface =
                Surface.makeRasterN32Premul((int) SHADOW.getWidth(), (int) SHADOW.getHeight())) {
            Canvas c = surface.getCanvas();
            c.clear(0);
            StarlampCardArt.shadow(c, d, 36, 36, W, H, W * .052f, hover);
            return surface.makeImageSnapshot();
        }
    }

    private Image bakeFace(StarlampDraw d, StarlampCard card) {
        int w = Math.round(FACE.getWidth() * density);
        int h = Math.round(FACE.getHeight() * density);
        try (Surface surface = Surface.makeRasterN32Premul(w, h)) {
            Canvas c = surface.getCanvas();
            c.clear(0);
            c.scale(density, density);
            StarlampCardArt.face(c, d, card, null, PAD, PAD, W, H, false);
            return surface.makeImageSnapshot();
        }
    }

    // Amortize cold rasterization over the start of the deal. If a client joins late
    // the normal draw path still works. Never require more than one new face per call.
    void prepareNext(StarlampDraw d, java.util.List<StarlampCard> hand) {
        if (preparing != hand) {
            preparing = hand;
            nextFace = 0;
        }
        while (nextFace < hand.size()) {
            StarlampCard card = hand.get(nextFace++);
            if (!faces.containsKey(card)) {
                faces.put(card, bakeFace(d, card));
                return;
            }
        }
    }

    void draw(Canvas c, StarlampDraw d, StarlampCard card, boolean highlight) {
        if (soft == null) soft = bakeShadow(d, false);
        if (highlight && raised == null) raised = bakeShadow(d, true);
        Image face = faces.get(card);
        if (face == null) {
            face = bakeFace(d, card);
            faces.put(card, face);
        }
        c.drawImageRect(
                highlight ? raised : soft, SHADOW_SRC, SHADOW, SamplingMode.LINEAR, null, true);
        c.drawImageRect(face, faceSrc, FACE, FILTER, null, false);
        if (highlight) d.strokeRRect(c, -W * .5f, -H * .5f, W, H, W * .052f, 0xFF7BE8DF, 2.4f);
    }

    @Override
    public void close() {
        for (Image image : faces.values()) image.close();
        faces.clear();
        preparing = null;
        nextFace = 0;
        if (soft != null) soft.close();
        if (raised != null) raised.close();
        soft = raised = null;
    }
}

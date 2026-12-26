/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

/** Keep the index rail stable while neighbouring cards move out of the way.
 * On a crowded fan the wheel moves the cards, not the pointer. */
public final class StarlampFan {
    private int focus = -1;
    private float anchor;
    private int viewport;
    private int size;
    private int lastLabel = -1;
    private String label = "";

    public static float spacing(int width, int count) {
        float portion = .54f + .085f * StarlampMotionArt.smooth(count, 10, 20);
        return Math.min(76, width * portion / Math.max(1, count));
    }

    public static boolean crowded(int width, int count) {
        return spacing(width, count) < 59;
    }

    public boolean pinned() {
        return focus >= 0;
    }

    public void reset() {
        focus = -1;
        lastLabel = -1;
    }

    public int scroll(float x, int width, int count, int current, double delta) {
        if (delta == 0 || current < 0 || !crowded(width, count)) return current;
        if (!pinned() || count != size || viewport != width || current != focus) {
            anchor = Math.max(149, Math.min(width - 149, x));
            viewport = width;
            size = count;
        }
        int steps = Math.max(1, Math.min(4, (int) Math.round(Math.abs(delta))));
        focus = Math.max(0, Math.min(count - 1, current + (delta > 0 ? -steps : steps)));
        return focus;
    }

    public float center(int width, int count, int i) {
        float step = spacing(width, count);
        if (!pinned() || width != viewport || size != count)
            return width * .5f + (i - (count - 1) * .5f) * step;
        if (i == focus) return anchor;
        float cap =
                i < focus ? (anchor - 134) / focus : (width - 107 - anchor) / (count - 1 - focus);
        return anchor + (i - focus) * Math.min(cap, step);
    }

    public int at(int width, int count, float x) {
        if (size != count || viewport != width) {
            reset();
            viewport = width;
            size = count;
        }
        if (!pinned()) {
            return Math.max(
                    0,
                    Math.min(
                            count - 1,
                            Math.round(
                                    (x - width * .5f) / spacing(width, count)
                                            + (count - 1) * .5f)));
        }
        if (Math.abs(x - anchor) < 6) return focus;
        int nearest = 0;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            float diff = Math.abs(x - center(width, count, i));
            if (diff < best) {
                nearest = i;
                best = diff;
            }
        }
        return nearest;
    }

    public String index(int i, int count) {
        if (i != lastLabel || size != count) {
            size = count;
            lastLabel = i;
            label = (i + 1) + " / " + count;
        }
        return label;
    }
}

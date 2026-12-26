/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import static cn.pixelmc.starlampcards.client.ui.StarlampDraw.withAlpha;
import static cn.pixelmc.starlampcards.client.ui.StarlampMotionArt.*;

import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardKind;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.MatchPhase;
import cn.pixelmc.starlampcards.network.TableSnapshot;

import io.github.humbleui.skija.Canvas;

/** One short impression on the felt when a server-confirmed card lands. */
public final class StarlampLanding {
    public static final float PLAY_FLIGHT_SECONDS = .38f;
    private int lastSeq = -1;
    private CardKind kind;
    private int accent, direction;
    private float age;
    private String stack;

    public void update(TableSnapshot snap, float dt, float remainingFlight, boolean reduced) {
        int seq = snap.lastActionSeq();
        boolean newAction = lastSeq >= 0 && lastSeq != seq;
        lastSeq = seq;
        if (reduced || snap.phase() == MatchPhase.LOBBY || snap.phase() == MatchPhase.FINISHED) {
            kind = null;
            return;
        }
        if (newAction) {
            kind = null;
            StarlampCard card = snap.lastActionCard();
            if (snap.lastActionType() != StarlampMatchEngine.ACTION_PLAY_CARD
                    || card == null
                    || card.isWild()) return;
            kind = card.kind();
            accent = card.color().light;
            direction = snap.counterClockwise() ? -1 : 1;
            if (kind == CardKind.DRAW_TWO) stack = "+" + Math.max(2, snap.pendingDrawStack());
            age =
                    -(snap.lastActionSeat() == snap.viewerSeat()
                            ? remainingFlight
                            : PLAY_FLIGHT_SECONDS);
        } else if (kind != null && (age += dt) > .98f) {
            kind = null;
        }
    }

    public void draw(Canvas c, StarlampDraw d, float x, float y) {
        if (kind == null || age <= 0) return;
        boolean ordinary = kind == CardKind.NUMBER;
        int glow = StarlampDraw.lerpColor(accent, LIGHT, .36f);
        float t = range(age, 0, ordinary ? .41f : .57f);
        ripple(
                c,
                d,
                x,
                y,
                t,
                ordinary ? 109 : 136,
                ordinary ? 66 : 75,
                glow,
                ordinary ? .64f : .88f);
        if (t < 1) {
            for (int i = 0; i < 8; i++) {
                float angle = (i + .5f) * .7853982f;
                float pos = out(t);
                star(
                        c,
                        d,
                        x + cos(angle) * (61 + pos * 49),
                        y + sin(angle) * (39 + pos * 35),
                        (ordinary ? 2.6f : 4.2f) * arc(t),
                        arc(t),
                        i % 2 == 0 ? glow : LIGHT);
            }
        }
        if (ordinary) return;
        float a = smooth(age, 0, .12f) * (1 - smooth(age, .51f, .96f));
        if (a < .01f) return;
        if (kind == CardKind.REVERSE) {
            float head = direction * (14 + out(range(age, 0, .90f)) * 183);
            for (int i = 0; i < 2; i++) {
                float deg = head + i * 180;
                float sweep =
                        direction * (88 * smooth(age, 0, .34f)) * (1 - smooth(age, .49f, .93f));
                c.drawArc(
                        x - 112,
                        y - 73,
                        x + 112,
                        y + 73,
                        deg - sweep,
                        sweep,
                        false,
                        d.stroke(withAlpha(INK, .56f * a), 6f));
                c.drawArc(
                        x - 112,
                        y - 73,
                        x + 112,
                        y + 73,
                        deg - sweep,
                        sweep,
                        false,
                        d.stroke(withAlpha(glow, a), 2.5f));
                float rad = deg * .017453293f;
                c.save();
                c.translate(x + 112 * cos(rad), y + 73 * sin(rad));
                c.rotate(
                        (float)
                                Math.toDegrees(
                                        Math.atan2(
                                                73 * direction * cos(rad),
                                                -112 * direction * sin(rad))));
                for (int side = -1; side <= 1; side += 2) {
                    c.drawLine(-7, side * 6, 2, 0, d.stroke(withAlpha(INK, .64f * a), 6));
                    c.drawLine(-7, side * 6, 2, 0, d.stroke(withAlpha(LIGHT, a), 3));
                }
                c.restore();
            }
            return;
        }
        // Keep the centre free for reading the face. Result and turn tags live below the pile.
        float tx = x + 99, ty = y + 10 - 28 * out(age * 2.8f);
        c.drawCircle(tx, ty, 21, d.fill(withAlpha(INK, .90f * a)));
        c.drawCircle(tx, ty, 19, d.stroke(withAlpha(glow, a), 1.3f));
        if (kind == CardKind.DRAW_TWO) {
            d.drawTextCentered(
                    c,
                    stack,
                    tx,
                    ty,
                    stack.length() > 2 ? 15 : 19,
                    true,
                    false,
                    withAlpha(LIGHT, a));
        } else {
            c.drawCircle(tx, ty, 10, d.stroke(withAlpha(LIGHT, a), 2.6f));
            float u = 7 * smooth(age, .08f, .22f);
            c.drawLine(tx - u, ty + u, tx + u, ty - u, d.stroke(withAlpha(LIGHT, a), 2.6f));
        }
        if (age < .42f) flare(c, d, tx - 14, ty - 14, 17, glow, arc(age / .42f) * .75f);
    }
}

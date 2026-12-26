/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.BufferKind;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.MatchPhase;
import cn.pixelmc.starlampcards.network.TableSnapshot;
import java.util.List;

/** Client input is speculative until an authoritative game transition replaces the snapshot. */
public final class StarlampInteraction {
    private int action, round;
    private MatchPhase pending;
    private BufferKind buffer;
    private int hidden = -1;
    private List<StarlampCard> hand = List.of();
    private double submitted;

    public static boolean inReleaseZone(float pressY, float y, float cardY, float height) {
        // Moving along the rail, even on a raised card, must not count as a throw.
        return Math.min(y, cardY) <= height * .62f && pressY - y >= 24;
    }

    public void submit(TableSnapshot snap, int cardIndex, double now) {
        hidden = cardIndex;
        hand = snap.ownHand();
        action = snap.lastActionSeq();
        round = snap.totalRounds();
        pending = snap.phase();
        buffer = snap.bufferKind();
        submitted = now;
    }

    public boolean pending() {
        return pending != null;
    }

    public int hidden() {
        return hidden;
    }

    /** Returns the index of a rejected play for the return animation, or -1. */
    public int update(TableSnapshot snap, double now) {
        if (!pending()) return -1;
        if (snap.lastActionSeq() != action
                || pending != snap.phase()
                || buffer != snap.bufferKind()
                || round != snap.totalRounds()
                || snap.activeSeat() != snap.viewerSeat()
                || !hand.equals(snap.ownHand())) {
            clear();
        } else if (now - submitted >= 3.0) {
            int restore = hidden;
            clear();
            return restore;
        }
        return -1;
    }

    private void clear() {
        pending = null;
        hidden = -1;
        hand = List.of();
    }
}

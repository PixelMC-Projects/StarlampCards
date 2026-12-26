/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client.ui;

import cn.pixelmc.starlampcards.game.StarlampMatchEngine.MatchPhase;

/**
 * One seat may get two consecutive turns. Only a playable turn (never a countdown, an
 * automatic draw or a toast) owns the lamp. All times are monotonic seconds since opening
 * the screen. A bubble or a repeated snapshot is deliberately not a new turn.
 */
public final class StarlampTurnSignal {
    public enum Cue {
        NONE,
        YOUR_TURN,
        REMINDER
    }

    private int lastPlayer = -1;
    private int lastRound = -1;
    private int playable;
    private int penalty;
    private String heading = "";
    private String caption = "";
    private boolean active, again, engaged, reminded;
    private double began;
    private float age;
    private float pickedAt;
    private float pickedBloom;
    private int lastViewer = -1;

    public Cue update(
            MatchPhase phase,
            int round,
            int activeSeat,
            int viewer,
            boolean[] mask,
            int stack,
            double now) {
        if (phase == MatchPhase.LOBBY || phase == MatchPhase.FINISHED || lastViewer != viewer) {
            lastPlayer = lastRound = -1;
            lastViewer = viewer;
        }
        if (phase != MatchPhase.PLAYING_TURN || viewer < 0 || activeSeat != viewer) {
            if (phase == MatchPhase.PLAYING_TURN) {
                lastPlayer = activeSeat;
                lastRound = round;
            }
            active = false;
            return Cue.NONE;
        }

        int count = 0;
        if (mask != null) for (boolean legal : mask) if (legal) count++;
        if (count == 0) {
            active = false;
            return Cue.NONE;
        }

        boolean start = lastRound != round || lastPlayer != viewer;
        if (start) {
            again = lastPlayer == viewer && lastRound >= 0;
            lastRound = round;
            lastPlayer = viewer;
            began = now;
            engaged = reminded = false;
        }
        if (start || count != playable || stack != penalty) {
            playable = count;
            penalty = stack;
            heading = stack > 0 ? "接招  +" + stack : again ? "又到你了" : "轮到你了";
            caption = stack > 0 ? "只可续叠 +2" : count + " 张可出";
        }
        active = true;
        age = (float) Math.max(0, now - began);
        if (start) return Cue.YOUR_TURN;
        if (!reminded && !engaged && age >= 6f) {
            reminded = true;
            return Cue.REMINDER;
        }
        return Cue.NONE;
    }

    public void engage() {
        if (active && !engaged) {
            pickedAt = age;
            pickedBloom = expansion(false);
            engaged = true;
        }
    }

    public boolean active() {
        return active;
    }

    public float age() {
        return age;
    }

    public int penalty() {
        return penalty;
    }

    public boolean waiting() {
        return !engaged && age >= 10f;
    }

    public String title() {
        return waiting() && penalty == 0 ? "等你出牌" : heading;
    }

    public String caption() {
        return caption;
    }

    /** No recurring alerts. A player who has already picked up a card can take their time. */
    public float accentTime() {
        if (engaged) return 2f;
        if (age < 3f) return age;
        if (age < 6f) return age - 3f;
        if (age < 10f) return age - 6f;
        return age - 10f;
    }

    public float fanWave(float distance, boolean reduced) {
        if (!active || reduced || engaged) return 0;
        float beat = accentTime();
        float t = (beat - (age < 3 ? .28f : 0) - .13f * distance) / .36f;
        if (t <= 0 || t >= 1) return 0;
        float height = age < 3 ? 1f : .43f;
        float u = 4f * t * (1f - t);
        return height * u * u;
    }

    public float expansion(boolean reduced) {
        if (reduced) return 0;
        if (engaged) return pickedBloom * (1 - StarlampMotionArt.smooth(age - pickedAt, 0, .23f));
        float t = waiting() ? age - 10 : age;
        return (waiting() ? StarlampMotionArt.smooth(t, 0, .34f) : 1)
                * (1f - StarlampMotionArt.smooth(t, .94f, 1.54f));
    }
}

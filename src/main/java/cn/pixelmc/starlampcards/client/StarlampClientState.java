/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client;

import cn.pixelmc.starlampcards.block.StarlampCardTableBlockEntity;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.BufferKind;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.MatchPhase;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.SoundCue;
import cn.pixelmc.starlampcards.network.TableSnapshot;
import cn.pixelmc.starlampcards.registry.StarlampRegistry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;

import javax.annotation.Nullable;

/** Client-side state holder, audio feedback router, and screen lifecycle controller. */
public final class StarlampClientState {
    @Nullable private static TableSnapshot currentSnapshot;
    private static int lastEventSeq = -1;
    private static MatchPhase lastPhase = MatchPhase.LOBBY;
    private static BufferKind lastBufferKind = BufferKind.NONE;
    private static int lastActiveSeat = -1;
    private static long phaseEnteredNs;

    private StarlampClientState() {}

    @Nullable
    public static TableSnapshot snapshot() {
        return currentSnapshot;
    }

    public static long phaseElapsedMs() {
        return Math.max(0L, (System.nanoTime() - phaseEnteredNs) / 1_000_000L);
    }

    public static void handleServerSync(TableSnapshot snap, boolean openScreen) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(snap.tablePos())
                        instanceof StarlampCardTableBlockEntity be) {
            be.applyClientSnapshotForRender(snap);
        }

        if (!openScreen
                && mc.screen instanceof StarlampTableScreen active
                && !active.shows(snap.tablePos())) return;
        boolean phaseChanged =
                currentSnapshot == null
                        || !currentSnapshot.tablePos().equals(snap.tablePos())
                        || snap.phase() != lastPhase
                        || snap.bufferKind() != lastBufferKind
                        || snap.activeSeat() != lastActiveSeat
                        || snap.totalRounds() != currentSnapshot.totalRounds()
                        || snap.phaseTotalTicks() != currentSnapshot.phaseTotalTicks()
                        || snap.phaseTimerTicks() > currentSnapshot.phaseTimerTicks();

        if (phaseChanged) {
            lastPhase = snap.phase();
            lastBufferKind = snap.bufferKind();
            lastActiveSeat = snap.activeSeat();
            // A duplicate full-timer snapshot (for example a chat bubble) is not a new spin.
            long progressTicks = Math.max(0, snap.phaseTotalTicks() - snap.phaseTimerTicks());
            phaseEnteredNs = System.nanoTime() - progressTicks * 50_000_000L;
        }

        if (snap.eventSequence() != lastEventSeq) {
            lastEventSeq = snap.eventSequence();
            if (snap.soundCue() == SoundCue.CARD_PLAY
                    && snap.lastActionType() == StarlampMatchEngine.ACTION_PLAY_CARD
                    && mc.screen instanceof StarlampTableScreen screen
                    && screen.shows(snap.tablePos())) {
                screen.scheduleLandingSound(snap.lastActionSeat() == snap.viewerSeat());
            } else {
                playSoundCue(mc, snap.soundCue());
            }
        }

        currentSnapshot = snap;

        if (snap.viewerSeat() < 0) {
            if (mc.screen instanceof StarlampTableScreen) {
                mc.setScreen(null);
            }
            return;
        }

        if (openScreen
                && (!(mc.screen instanceof StarlampTableScreen active)
                        || !active.shows(snap.tablePos()))) {
            mc.setScreen(new StarlampTableScreen(snap.tablePos()));
        }
    }

    public static void clearLocal() {
        currentSnapshot = null;
        lastEventSeq = -1;
        lastPhase = MatchPhase.LOBBY;
        lastBufferKind = BufferKind.NONE;
        lastActiveSeat = -1;
        StarlampSkinCache.clear();
    }

    private static void playCustom(Minecraft mc, SoundEvent event, float pitch, float volume) {
        if (mc == null || event == null) return;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, volume));
    }

    public static void playLocalUiClick(Minecraft mc) {
        playCustom(mc, StarlampRegistry.SOUND_UI_CLICK.get(), 1.0f, 0.50f);
    }

    public static void playCardPickUp(Minecraft mc) {
        playCustom(mc, StarlampRegistry.SOUND_CARD_PICKUP.get(), 1.02f, 0.62f);
    }

    public static void playCardThrow(Minecraft mc) {
        playCustom(mc, StarlampRegistry.SOUND_CARD_THROW.get(), 1.0f, 0.68f);
    }

    public static void playCardReject(Minecraft mc) {
        playCustom(mc, StarlampRegistry.SOUND_CARD_REJECT.get(), 1.0f, 0.48f);
    }

    public static void playLocalColorPickChime(Minecraft mc) {
        playCustom(mc, StarlampRegistry.SOUND_COLOR_PICK.get(), 1.0f, 0.56f);
    }

    public static void playWheelTick(Minecraft mc, float pitch) {
        playCustom(mc, StarlampRegistry.SOUND_WHEEL_TICK.get(), pitch, 0.36f);
    }

    public static void playDeal(Minecraft mc, float pitch) {
        playCustom(mc, StarlampRegistry.SOUND_CARD_DRAW.get(), pitch, .27f);
    }

    public static void playTurnYours(Minecraft mc, boolean reminder) {
        playCustom(
                mc,
                StarlampRegistry.SOUND_TURN_YOURS.get(),
                reminder ? .90f : 1f,
                reminder ? .31f : .56f);
    }

    static void playSoundCue(Minecraft mc, SoundCue cue) {
        if (cue == null || cue == SoundCue.NONE) return;
        switch (cue) {
            case CARD_PLAY -> playCustom(mc, StarlampRegistry.SOUND_CARD_PLAY.get(), 1.0f, 0.78f);
            case CARD_DRAW -> playCustom(mc, StarlampRegistry.SOUND_CARD_DRAW.get(), 1.0f, 0.68f);
            case COLOR_PICK -> playLocalColorPickChime(mc);
            case WHEEL_START ->
                    playCustom(mc, StarlampRegistry.SOUND_WHEEL_START.get(), 1.0f, 0.52f);
            case WHEEL_STOP -> playCustom(mc, StarlampRegistry.SOUND_WHEEL_STOP.get(), 1.0f, 0.56f);
            case STARTIDE_SAFE ->
                    playCustom(mc, StarlampRegistry.SOUND_STARTIDE_SAFE.get(), 1.0f, 0.54f);
            case STARTIDE_HIT ->
                    playCustom(mc, StarlampRegistry.SOUND_STARTIDE_HIT.get(), 1.0f, 0.60f);
            case BUBBLE_POP -> playCustom(mc, StarlampRegistry.SOUND_BUBBLE_POP.get(), 1.0f, 0.48f);
            case MATCH_WIN -> playCustom(mc, StarlampRegistry.SOUND_MATCH_WIN.get(), 1.0f, 0.62f);
            default -> {}
        }
    }
}

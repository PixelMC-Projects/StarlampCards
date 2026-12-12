/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.network;

import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;
import cn.pixelmc.starlampcards.game.StarlampCard.CardKind;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.BufferKind;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.MatchPhase;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.RankSummary;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.SoundCue;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * Per-viewer anti-peek snapshot of a Starlamp Card Table. Contains full public state + ONLY the
 * receiving player's own private hand & legal move mask.
 */
public record TableSnapshot(
        BlockPos tablePos,
        int viewerSeat,
        MatchPhase phase,
        BufferKind bufferKind,
        int hostSeat,
        int activeSeat,
        boolean counterClockwise,
        @Nullable CardColor activeColor,
        @Nullable CardColor topWildDisplayColor,
        @Nullable StarlampCard topDiscard,
        int pendingDrawStack,
        boolean starTideActive,
        int starTideCasterSeat,
        int phaseTimerTicks,
        int phaseTotalTicks,
        int wheelTargetSector,
        boolean starTideOutcomeDanger,
        int totalRounds,
        int elapsedSeconds,
        int winnerSeat,
        @Nullable StarlampCard winningCard,
        int eventSequence,
        SoundCue soundCue,
        List<PublicSeat> seats,
        List<StarlampCard> ownHand,
        boolean[] ownPlayableMask,
        List<RankSummary> rankings,
        int lastActionSeq,
        int lastActionSeat,
        int lastActionType,
        @Nullable StarlampCard lastActionCard,
        int lastToastSeq,
        int lastToastKind,
        int lastToastAccent,
        String lastToastTitle,
        String lastToastDetail) {

    public record PublicSeat(
            int index,
            boolean occupied,
            boolean isAi,
            @Nullable UUID playerUuid,
            String name,
            int avatarVariant,
            int cardCount,
            String bubbleText) {}

    public static TableSnapshot fromEngine(BlockPos pos, StarlampMatchEngine eng, int viewerSeat) {
        List<PublicSeat> seats = new ArrayList<>(StarlampMatchEngine.MAX_SEATS);
        for (int i = 0; i < StarlampMatchEngine.MAX_SEATS; i++) {
            StarlampMatchEngine.Seat s = eng.seat(i);
            seats.add(
                    new PublicSeat(
                            i,
                            s.occupied,
                            s.isAi,
                            s.playerUuid,
                            s.name,
                            s.avatarVariant,
                            s.hand.size(),
                            s.bubbleText));
        }

        List<StarlampCard> hand =
                (viewerSeat >= 0
                                && viewerSeat < StarlampMatchEngine.MAX_SEATS
                                && eng.seat(viewerSeat).occupied)
                        ? List.copyOf(eng.seat(viewerSeat).hand)
                        : List.of();
        boolean[] mask =
                (viewerSeat >= 0
                                && viewerSeat < StarlampMatchEngine.MAX_SEATS
                                && eng.seat(viewerSeat).occupied)
                        ? eng.playableMaskFor(viewerSeat)
                        : new boolean[0];
        List<RankSummary> ranks =
                eng.phase() == MatchPhase.FINISHED ? eng.buildRankings() : List.of();

        return new TableSnapshot(
                pos.immutable(),
                viewerSeat,
                eng.phase(),
                eng.bufferKind(),
                eng.hostSeat(),
                eng.activeSeat(),
                eng.counterClockwise(),
                eng.activeColor(),
                eng.topWildDisplayColor(),
                eng.topDiscard(),
                eng.pendingDrawStack(),
                eng.starTideActive(),
                eng.starTideCasterSeat(),
                eng.phaseTimerTicks(),
                eng.phaseTotalTicks(),
                eng.wheelTargetSector(),
                eng.starTideOutcomeDanger(),
                eng.totalRounds(),
                eng.matchElapsedSeconds(),
                eng.winnerSeat(),
                eng.winningCard(),
                eng.eventSequence(),
                eng.lastSoundCue(),
                seats,
                hand,
                mask,
                ranks,
                eng.lastActionSeq(),
                eng.lastActionSeat(),
                eng.lastActionType(),
                eng.lastActionCard(),
                eng.lastToastSeq(),
                eng.lastToastKind(),
                eng.lastToastAccent(),
                eng.lastToastTitle(),
                eng.lastToastDetail());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(tablePos);
        buf.writeVarInt(viewerSeat);
        buf.writeEnum(phase);
        buf.writeEnum(bufferKind);
        buf.writeVarInt(hostSeat);
        buf.writeVarInt(activeSeat);
        buf.writeBoolean(counterClockwise);
        writeNullableColor(buf, activeColor);
        writeNullableColor(buf, topWildDisplayColor);
        writeNullableCard(buf, topDiscard);
        buf.writeVarInt(pendingDrawStack);
        buf.writeBoolean(starTideActive);
        buf.writeVarInt(starTideCasterSeat);
        buf.writeVarInt(phaseTimerTicks);
        buf.writeVarInt(phaseTotalTicks);
        buf.writeVarInt(wheelTargetSector);
        buf.writeBoolean(starTideOutcomeDanger);
        buf.writeVarInt(totalRounds);
        buf.writeVarInt(elapsedSeconds);
        buf.writeVarInt(winnerSeat);
        writeNullableCard(buf, winningCard);
        buf.writeVarInt(eventSequence);
        buf.writeEnum(soundCue);

        buf.writeVarInt(seats.size());
        for (PublicSeat s : seats) {
            buf.writeVarInt(s.index());
            buf.writeBoolean(s.occupied());
            buf.writeBoolean(s.isAi());
            buf.writeBoolean(s.playerUuid() != null);
            if (s.playerUuid() != null) buf.writeUUID(s.playerUuid());
            buf.writeUtf(s.name(), 32);
            buf.writeVarInt(s.avatarVariant());
            buf.writeVarInt(s.cardCount());
            buf.writeUtf(s.bubbleText() == null ? "" : s.bubbleText(), 32);
        }

        buf.writeVarInt(ownHand.size());
        for (StarlampCard c : ownHand) {
            writeCard(buf, c);
        }
        buf.writeVarInt(ownPlayableMask.length);
        for (boolean b : ownPlayableMask) {
            buf.writeBoolean(b);
        }

        buf.writeVarInt(rankings.size());
        for (RankSummary r : rankings) {
            buf.writeVarInt(r.rank());
            buf.writeVarInt(r.seatIndex());
            buf.writeUtf(r.name(), 32);
            buf.writeBoolean(r.isHost());
            buf.writeBoolean(r.isAi());
            buf.writeBoolean(r.playerUuid() != null);
            if (r.playerUuid() != null) buf.writeUUID(r.playerUuid());
            buf.writeVarInt(r.avatarVariant());
            buf.writeVarInt(r.remainingCards());
            buf.writeUtf(r.note(), 64);
        }

        buf.writeVarInt(lastActionSeq);
        buf.writeVarInt(lastActionSeat);
        buf.writeVarInt(lastActionType);
        writeNullableCard(buf, lastActionCard);
        buf.writeVarInt(lastToastSeq);
        buf.writeVarInt(lastToastKind);
        buf.writeInt(lastToastAccent);
        buf.writeUtf(lastToastTitle == null ? "" : lastToastTitle, 48);
        buf.writeUtf(lastToastDetail == null ? "" : lastToastDetail, 64);
    }

    public static TableSnapshot decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int viewerSeat = buf.readVarInt();
        MatchPhase phase = buf.readEnum(MatchPhase.class);
        BufferKind bufferKind = buf.readEnum(BufferKind.class);
        int hostSeat = buf.readVarInt();
        int activeSeat = buf.readVarInt();
        boolean ccw = buf.readBoolean();
        CardColor activeColor = readNullableColor(buf);
        CardColor topWildCol = readNullableColor(buf);
        StarlampCard topDiscard = readNullableCard(buf);
        int pendingStack = buf.readVarInt();
        boolean starTide = buf.readBoolean();
        int starTideCaster = buf.readVarInt();
        int timer = buf.readVarInt();
        int totalTimer = buf.readVarInt();
        int wheelSector = buf.readVarInt();
        boolean starTideDanger = buf.readBoolean();
        int rounds = buf.readVarInt();
        int elapsedSec = buf.readVarInt();
        int winnerSeat = buf.readVarInt();
        StarlampCard winCard = readNullableCard(buf);
        int evSeq = buf.readVarInt();
        SoundCue cue = buf.readEnum(SoundCue.class);

        int seatCount = buf.readVarInt();
        List<PublicSeat> seats = new ArrayList<>(seatCount);
        for (int i = 0; i < seatCount; i++) {
            int idx = buf.readVarInt();
            boolean occ = buf.readBoolean();
            boolean ai = buf.readBoolean();
            UUID uuid = buf.readBoolean() ? buf.readUUID() : null;
            String name = buf.readUtf(32);
            int variant = buf.readVarInt();
            int cards = buf.readVarInt();
            String bubble = buf.readUtf(32);
            seats.add(new PublicSeat(idx, occ, ai, uuid, name, variant, cards, bubble));
        }

        int handLen = buf.readVarInt();
        List<StarlampCard> hand = new ArrayList<>(handLen);
        for (int i = 0; i < handLen; i++) {
            hand.add(readCard(buf));
        }
        int maskLen = buf.readVarInt();
        boolean[] mask = new boolean[maskLen];
        for (int i = 0; i < maskLen; i++) {
            mask[i] = buf.readBoolean();
        }

        int rankLen = buf.readVarInt();
        List<RankSummary> ranks = new ArrayList<>(rankLen);
        for (int i = 0; i < rankLen; i++) {
            int rk = buf.readVarInt();
            int si = buf.readVarInt();
            String nm = buf.readUtf(32);
            boolean host = buf.readBoolean();
            boolean ai = buf.readBoolean();
            UUID u = buf.readBoolean() ? buf.readUUID() : null;
            int av = buf.readVarInt();
            int rem = buf.readVarInt();
            String note = buf.readUtf(64);
            ranks.add(new RankSummary(rk, si, nm, host, ai, u, av, rem, note));
        }

        int actSeq = buf.readVarInt();
        int actSeat = buf.readVarInt();
        int actType = buf.readVarInt();
        StarlampCard actCard = readNullableCard(buf);
        int toastSeq = buf.readVarInt();
        int toastKind = buf.readVarInt();
        int toastAccent = buf.readInt();
        String toastTitle = buf.readUtf(48);
        String toastDetail = buf.readUtf(64);

        return new TableSnapshot(
                pos,
                viewerSeat,
                phase,
                bufferKind,
                hostSeat,
                activeSeat,
                ccw,
                activeColor,
                topWildCol,
                topDiscard,
                pendingStack,
                starTide,
                starTideCaster,
                timer,
                totalTimer,
                wheelSector,
                starTideDanger,
                rounds,
                elapsedSec,
                winnerSeat,
                winCard,
                evSeq,
                cue,
                seats,
                hand,
                mask,
                ranks,
                actSeq,
                actSeat,
                actType,
                actCard,
                toastSeq,
                toastKind,
                toastAccent,
                toastTitle,
                toastDetail);
    }

    private static void writeNullableColor(FriendlyByteBuf buf, @Nullable CardColor color) {
        buf.writeBoolean(color != null);
        if (color != null) buf.writeEnum(color);
    }

    @Nullable
    private static CardColor readNullableColor(FriendlyByteBuf buf) {
        return buf.readBoolean() ? buf.readEnum(CardColor.class) : null;
    }

    private static void writeNullableCard(FriendlyByteBuf buf, @Nullable StarlampCard card) {
        buf.writeBoolean(card != null);
        if (card != null) writeCard(buf, card);
    }

    @Nullable
    private static StarlampCard readNullableCard(FriendlyByteBuf buf) {
        return buf.readBoolean() ? readCard(buf) : null;
    }

    private static void writeCard(FriendlyByteBuf buf, StarlampCard card) {
        buf.writeEnum(card.color());
        buf.writeEnum(card.kind());
        buf.writeVarInt(card.number());
    }

    private static StarlampCard readCard(FriendlyByteBuf buf) {
        CardColor col = buf.readEnum(CardColor.class);
        CardKind kind = buf.readEnum(CardKind.class);
        int num = buf.readVarInt();
        return new StarlampCard(col, kind, num);
    }
}

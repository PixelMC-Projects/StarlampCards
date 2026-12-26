/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.game;

import cn.pixelmc.starlampcards.game.StarlampAiPlayer.Remark;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;
import cn.pixelmc.starlampcards.game.StarlampCard.CardKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * Authoritative pure-Java game engine for Starlamp Cards (星灯纸牌). Zero Minecraft dependency so every
 * rule and edge case can be verified offline with unit tests.
 */
public final class StarlampMatchEngine {
    public static final int MAX_SEATS = 4;
    public static final int STARTING_HAND_SIZE = 7;

    // Public 3D tabletop action telemetry types (synced to seated & bystander clients)
    public static final int ACTION_NONE = 0;
    public static final int ACTION_PLAY_CARD = 1;
    public static final int ACTION_DRAW_CARD = 2;
    public static final int ACTION_WIN = 3;

    public static final int TOAST_NONE = 0;
    public static final int TOAST_TURN = 1;
    public static final int TOAST_SKIP = 2;
    public static final int TOAST_REVERSE = 3;
    public static final int TOAST_DRAW_TWO = 4;
    public static final int TOAST_AUTO_DRAW = 5;
    public static final int TOAST_WILD_COLOR = 6;
    public static final int TOAST_WHEEL = 7;
    public static final int TOAST_STARTIDE = 8;

    /** Clockwise wheel sectors (+0 & +2 swapped per user spec). */
    public static final int[] WHEEL_SECTORS = {2, 0, 4, 8};

    public static final int AUTO_DRAW_TICKS = 50;
    public static final int ACTION_CARD_BUFFER_TICKS = 36;
    public static final int SKIPPED_HOLD_TICKS = 46;
    public static final int POST_DRAW_HOLD_TICKS = 28;
    public static final int PRE_WHEEL_BUFFER_TICKS = 48;
    public static final int PRE_STARTIDE_BUFFER_TICKS = 48;
    public static final int TURN_PRE_BUFFER_TICKS = 18;
    public static final int OPENING_DEAL_TICKS = 62;

    public static boolean openingDeal(MatchPhase phase, BufferKind kind, int round, int duration) {
        return phase == MatchPhase.ACTION_BUFFER
                && kind == BufferKind.TURN_PRE_DELAY
                && round == 1
                && duration == OPENING_DEAL_TICKS;
    }

    public static final int AI_BUFFER_TICKS = 34;
    public static final int WHEEL_SPIN_TICKS = 68;
    public static final int STARTIDE_SPIN_TICKS = 64;
    public static final int AI_THINK_MIN_TICKS = 18;
    public static final int AI_THINK_MAX_TICKS = 28;
    public static final int BUBBLE_DURATION_TICKS = 70;

    public enum MatchPhase {
        LOBBY,
        ACTION_BUFFER,
        PLAYING_TURN,
        CHOOSING_COLOR,
        WHEEL_SPIN,
        STARTIDE_SPIN,
        FINISHED
    }

    /** Specific pending action during MatchPhase.ACTION_BUFFER. */
    public enum BufferKind {
        NONE,
        ACTION_CARD_DELAY,
        SKIPPED_HOLD,
        POST_DRAW_HOLD,
        TURN_PRE_DELAY,
        PRE_DRAW,
        PRE_WHEEL,
        PRE_STARTIDE
    }

    public enum SoundCue {
        NONE,
        CARD_PLAY,
        CARD_DRAW,
        COLOR_PICK,
        WHEEL_START,
        WHEEL_STOP,
        STARTIDE_SAFE,
        STARTIDE_HIT,
        BUBBLE_POP,
        MATCH_WIN
    }

    public static final class Seat {
        public final int index; // 0=N, 1=E, 2=S, 3=W
        public boolean occupied;
        public boolean isAi;
        public UUID playerUuid;
        public String name = "";
        public int avatarVariant; // 0..3 visual fallback / AI doll kind
        public final List<StarlampCard> hand = new ArrayList<>();
        public String bubbleText = "";
        public int bubbleTicksLeft;
        private String lastAiLine = "";
        public int starTideDodges;
        public int starTideHits;
        public int wheelTotalDrawn;

        public Seat(int index) {
            this.index = index;
            this.avatarVariant = index;
        }

        public void clear() {
            occupied = false;
            isAi = false;
            playerUuid = null;
            name = "";
            hand.clear();
            bubbleText = "";
            bubbleTicksLeft = 0;
            lastAiLine = "";
            starTideDodges = 0;
            starTideHits = 0;
            wheelTotalDrawn = 0;
        }

        public void resetMatchStats() {
            hand.clear();
            bubbleText = "";
            bubbleTicksLeft = 0;
            lastAiLine = "";
            starTideDodges = 0;
            starTideHits = 0;
            wheelTotalDrawn = 0;
        }
    }

    public record RankSummary(
            int rank,
            int seatIndex,
            String name,
            boolean isHost,
            boolean isAi,
            UUID playerUuid,
            int avatarVariant,
            int remainingCards,
            String note) {}

    /**
     * Authoritative match completion summary for server-side leaderboard attribution.
     *
     * <p>{@code qualifiedRealHumanWin} is true ONLY when at least 2 distinct real human players
     * started the match, at least 2 of those real humans remained seated through completion (never
     * abandoning/disconnecting to AI takeover), and the winner is one of those real humans.
     */
    public record MatchOutcome(
            UUID matchId,
            @Nullable UUID winnerUuid,
            String winnerName,
            int initialHumanCount,
            int finishingHumanCount,
            boolean qualifiedRealHumanWin) {}

    private final Random rng;
    // Dialogue frequency must not affect shuffles, spins, or AI decisions.
    private final Random chatter = new Random();
    private final Seat[] seats = new Seat[MAX_SEATS];
    private final List<StarlampCard> drawPile = new ArrayList<>();
    private final List<StarlampCard> discardPile = new ArrayList<>();

    private MatchPhase phase = MatchPhase.LOBBY;
    private int hostSeat = -1;
    private int activeSeat = 0;
    private boolean counterClockwise = true;

    /** Null means FREE COLOR (right after WILD_WHEEL or WILD_STARTIDE). */
    private CardColor activeColor = CardColor.FROST;

    /** Chosen display background color when top discard card is WILD_COLOR; null otherwise. */
    private CardColor topWildDisplayColor = null;

    private int pendingDrawStack = 0;
    private boolean starTideActive = false;
    private int starTideCasterSeat = -1;

    // Active animation/timer states (synchronized to clients for buttery 60fps Skija interpolation)
    private int phaseTimerTicks = 0;
    private int phaseTotalTicks = 0;
    private int wheelTargetSector = 0; // 0=+2, 1=+0, 2=+4, 3=+8
    private int wheelVictimSeat = -1;
    private boolean starTideOutcomeDanger = false;
    private int starTideTargetSeat = -1;
    private boolean autoDrawPending = false;
    private BufferKind bufferKind = BufferKind.NONE;
    private int bufferedNextSeat = -1;
    private int aiThinkTicks = 0;

    // Match telemetry for the HUB-style Result Chronicle
    private int totalRounds = 0;
    private int matchElapsedTicks = 0;
    private int winnerSeat = -1;
    private StarlampCard winningCard = null;
    @Nullable private UUID currentMatchId = null;
    private final Set<UUID> matchInitialHumans = new HashSet<>();
    private final Set<UUID> matchAbandonedHumans = new HashSet<>();
    @Nullable private MatchOutcome pendingOutcome = null;
    private int nextAiNameCursor = 0;
    private int eventSequence = 0;
    private SoundCue lastSoundCue = SoundCue.NONE;
    private int lastActionSeq = 0;
    private int lastActionSeat = -1;
    private int lastActionType = ACTION_NONE;
    @Nullable private StarlampCard lastActionCard = null;
    private int lastToastSeq = 0;
    private int lastToastKind = TOAST_NONE;
    private int lastToastAccent = 0xFFE4C98E;
    private String lastToastTitle = "";
    private String lastToastDetail = "";
    private boolean dirty = true;

    public StarlampMatchEngine() {
        this(new Random());
    }

    public StarlampMatchEngine(Random rng) {
        this.rng = rng;
        for (int i = 0; i < MAX_SEATS; i++) {
            seats[i] = new Seat(i);
        }
    }

    // -------------------------------------------------------------------------
    // Lobby & Seat Management
    // -------------------------------------------------------------------------

    public int seatOfPlayer(UUID uuid) {
        if (uuid == null) return -1;
        for (int i = 0; i < MAX_SEATS; i++) {
            if (seats[i].occupied && !seats[i].isAi && uuid.equals(seats[i].playerUuid)) {
                return i;
            }
        }
        return -1;
    }

    /** Seats a human player; returns assigned seat index [0..3], or -1 if full / match running. */
    public int joinHuman(UUID uuid, String name, int preferredSeat) {
        int existing = seatOfPlayer(uuid);
        if (existing >= 0) {
            seats[existing].name = name;
            markDirty();
            return existing;
        }
        if (phase != MatchPhase.LOBBY) {
            return -1;
        }
        int chosen = -1;
        if (preferredSeat >= 0 && preferredSeat < MAX_SEATS && !seats[preferredSeat].occupied) {
            chosen = preferredSeat;
        } else {
            for (int i = 0; i < MAX_SEATS; i++) {
                if (!seats[i].occupied) {
                    chosen = i;
                    break;
                }
            }
        }
        if (chosen < 0) return -1;
        Seat s = seats[chosen];
        s.clear();
        s.occupied = true;
        s.isAi = false;
        s.playerUuid = uuid;
        s.name = name;
        s.avatarVariant =
                Math.floorMod(uuid.hashCode(), 2); // 0=PLAYER_RABBIT, 1=PLAYER_CLOUD fallback
        if (hostSeat < 0 || !seats[hostSeat].occupied || seats[hostSeat].isAi) {
            hostSeat = chosen;
        }
        markDirty();
        return chosen;
    }

    /** Handles a human player standing up or disconnecting. */
    public void leaveHuman(UUID uuid) {
        int idx = seatOfPlayer(uuid);
        if (idx < 0) return;

        if (phase == MatchPhase.LOBBY || phase == MatchPhase.FINISHED) {
            seats[idx].clear();
            reassignHost();
            if (humanCount() == 0) {
                resetToEmptyLobby();
            }
            markDirty();
            return;
        }

        // Mid-match protection: convert departing human into AI substitute so remaining players
        // never stall; record abandonment so a 2-human table degraded to 1 human + AI cannot count.
        Seat s = seats[idx];
        if (s.playerUuid != null) {
            matchAbandonedHumans.add(s.playerUuid);
        }
        s.isAi = true;
        s.playerUuid = null;
        int aiIdx = pickUnusedAiIndex();
        s.name = StarlampAiPlayer.AI_NAMES[aiIdx];
        s.avatarVariant = aiIdx;
        reassignHost();
        if (humanCount() == 0) {
            resetToEmptyLobby();
        } else if (activeSeat == idx) {
            if (phase == MatchPhase.CHOOSING_COLOR) {
                pickWildColor(
                        idx, StarlampAiPlayer.chooseWildColor(s.hand, activeColor, totalRounds));
            } else if (phase == MatchPhase.PLAYING_TURN && !autoDrawPending) {
                aiThinkTicks = AI_THINK_MIN_TICKS;
            }
        }
        markDirty();
    }

    public boolean addAiAtSeat(int requesterSeat, int targetSeat) {
        if (phase != MatchPhase.LOBBY) return false;
        if (hostSeat < 0 || requesterSeat < 0 || requesterSeat >= MAX_SEATS) return false;
        if (requesterSeat != hostSeat) return false;
        if (targetSeat < 0 || targetSeat >= MAX_SEATS) return false;
        if (seats[targetSeat].occupied) return false;

        Seat s = seats[targetSeat];
        s.clear();
        s.occupied = true;
        s.isAi = true;
        int aiIdx = pickUnusedAiIndex();
        s.name = StarlampAiPlayer.AI_NAMES[aiIdx];
        s.avatarVariant = aiIdx; // 0=雪鸮, 1=灰狐, 2=松鼠, 3=银鹿
        markDirty();
        return true;
    }

    public boolean removeAiAtSeat(int requesterSeat, int targetSeat) {
        if (phase != MatchPhase.LOBBY) return false;
        if (hostSeat < 0 || requesterSeat < 0 || requesterSeat >= MAX_SEATS) return false;
        if (requesterSeat != hostSeat) return false;
        if (targetSeat < 0 || targetSeat >= MAX_SEATS) return false;
        if (!seats[targetSeat].occupied || !seats[targetSeat].isAi) return false;

        seats[targetSeat].clear();
        markDirty();
        return true;
    }

    public void resetToEmptyLobby() {
        for (Seat s : seats) {
            s.clear();
        }
        drawPile.clear();
        discardPile.clear();
        phase = MatchPhase.LOBBY;
        hostSeat = -1;
        activeSeat = 0;
        counterClockwise = true;
        activeColor = CardColor.FROST;
        topWildDisplayColor = null;
        pendingDrawStack = 0;
        starTideActive = false;
        starTideCasterSeat = -1;
        phaseTimerTicks = 0;
        phaseTotalTicks = 0;
        autoDrawPending = false;
        bufferKind = BufferKind.NONE;
        bufferedNextSeat = -1;
        aiThinkTicks = 0;
        totalRounds = 0;
        matchElapsedTicks = 0;
        winnerSeat = -1;
        winningCard = null;
        currentMatchId = null;
        matchInitialHumans.clear();
        matchAbandonedHumans.clear();
        pendingOutcome = null;
        clearActionTelemetry();
        markDirty();
    }

    public boolean returnToLobby(int requesterSeat) {
        if (phase != MatchPhase.FINISHED) return false;
        if (requesterSeat != hostSeat && hostSeat >= 0) return false;
        for (Seat s : seats) {
            if (s.occupied) s.resetMatchStats();
        }
        drawPile.clear();
        discardPile.clear();
        phase = MatchPhase.LOBBY;
        pendingDrawStack = 0;
        starTideActive = false;
        starTideCasterSeat = -1;
        topWildDisplayColor = null;
        phaseTimerTicks = 0;
        phaseTotalTicks = 0;
        autoDrawPending = false;
        bufferKind = BufferKind.NONE;
        bufferedNextSeat = -1;
        winnerSeat = -1;
        winningCard = null;
        currentMatchId = null;
        matchInitialHumans.clear();
        matchAbandonedHumans.clear();
        pendingOutcome = null;
        clearActionTelemetry();
        markDirty();
        return true;
    }

    // -------------------------------------------------------------------------
    // Match Start & Turn Progression
    // -------------------------------------------------------------------------

    public boolean startMatch(int requesterSeat) {
        if (phase != MatchPhase.LOBBY && phase != MatchPhase.FINISHED) return false;
        if (requesterSeat < 0 || requesterSeat >= MAX_SEATS) return false;
        if (hostSeat >= 0 && requesterSeat != hostSeat) return false;
        int playerCount = occupiedCount();
        if (playerCount < 2) return false;

        buildFreshDeck();
        for (Seat s : seats) {
            if (s.occupied) {
                s.resetMatchStats();
                for (int c = 0; c < STARTING_HAND_SIZE; c++) {
                    s.hand.add(drawOneFromPile());
                }
                sortHand(s);
            }
        }

        // Flip an opening number card so every match begins cleanly
        discardPile.clear();
        StarlampCard opener = null;
        List<StarlampCard> skipped = new ArrayList<>();
        while (!drawPile.isEmpty()) {
            StarlampCard candidate = drawPile.remove(drawPile.size() - 1);
            if (candidate.kind() == CardKind.NUMBER) {
                opener = candidate;
                break;
            }
            skipped.add(candidate);
        }
        if (opener == null) {
            opener = StarlampCard.number(CardColor.FROST, 7);
        }
        drawPile.addAll(skipped);
        Collections.shuffle(drawPile, rng);
        discardPile.add(opener);

        counterClockwise = true;
        activeColor = opener.color();
        topWildDisplayColor = null;
        pendingDrawStack = 0;
        starTideActive = false;
        starTideCasterSeat = -1;
        totalRounds = 1;
        matchElapsedTicks = 0;
        winnerSeat = -1;
        winningCard = null;
        currentMatchId = UUID.randomUUID();
        matchInitialHumans.clear();
        matchAbandonedHumans.clear();
        pendingOutcome = null;
        for (Seat s : seats) {
            if (s.occupied && !s.isAi && s.playerUuid != null) {
                matchInitialHumans.add(s.playerUuid);
            }
        }
        clearActionTelemetry();
        emitSound(SoundCue.CARD_PLAY);
        // Use the existing non-interactive buffer on the wire. Finish the public deal before
        // showing a playable hand or starting a no-moves countdown, including for an AI opener.
        activeSeat = randomOccupiedSeat(playerCount);
        autoDrawPending = false;
        aiThinkTicks = 0;
        enterInteractiveBuffer(BufferKind.TURN_PRE_DELAY, OPENING_DEAL_TICKS);
        return true;
    }

    /** Advances match timers & AI decisions by 1 server tick (20 ticks/sec). */
    public void tick() {
        boolean changed = false;
        for (Seat s : seats) {
            if (s.bubbleTicksLeft > 0) {
                s.bubbleTicksLeft--;
                if (s.bubbleTicksLeft == 0) {
                    s.bubbleText = "";
                    changed = true;
                }
            }
        }

        if (phase == MatchPhase.LOBBY || phase == MatchPhase.FINISHED) {
            if (changed) markDirty();
            return;
        }

        matchElapsedTicks++;

        switch (phase) {
            case ACTION_BUFFER -> {
                if (phaseTimerTicks > 0) {
                    phaseTimerTicks--;
                }
                if (phaseTimerTicks <= 0) {
                    resolveActionBuffer();
                    changed = true;
                }
            }
            case STARTIDE_SPIN -> {
                if (phaseTimerTicks > 0) {
                    phaseTimerTicks--;
                }
                if (phaseTimerTicks <= 0) {
                    resolveStarTideSpin();
                    changed = true;
                }
            }
            case WHEEL_SPIN -> {
                if (phaseTimerTicks > 0) {
                    phaseTimerTicks--;
                }
                if (phaseTimerTicks <= 0) {
                    resolveWheelSpin();
                    changed = true;
                }
            }
            case CHOOSING_COLOR -> {
                if (seats[activeSeat].isAi) {
                    if (aiThinkTicks > 0) {
                        aiThinkTicks--;
                    }
                    if (aiThinkTicks <= 0) {
                        CardColor pick =
                                StarlampAiPlayer.chooseWildColor(
                                        seats[activeSeat].hand, activeColor, totalRounds);
                        pickWildColor(activeSeat, pick);
                        changed = true;
                    }
                }
            }
            case PLAYING_TURN -> {
                if (autoDrawPending) {
                    if (phaseTimerTicks > 0) {
                        phaseTimerTicks--;
                    }
                    if (phaseTimerTicks <= 0) {
                        executeAutoDrawAndSkip();
                        changed = true;
                    }
                } else if (seats[activeSeat].isAi) {
                    if (aiThinkTicks > 0) {
                        aiThinkTicks--;
                    }
                    if (aiThinkTicks <= 0) {
                        executeAiPlay();
                        changed = true;
                    }
                }
            }
            default -> {}
        }

        if (changed) markDirty();
    }

    // -------------------------------------------------------------------------
    // Player Actions
    // -------------------------------------------------------------------------

    /** Attempts to play hand[cardIndex] for seatIndex. Returns true if legal & accepted. */
    public boolean playCard(int seatIndex, int cardIndex) {
        if (phase != MatchPhase.PLAYING_TURN || autoDrawPending) return false;
        if (seatIndex != activeSeat) return false;
        Seat seat = seats[seatIndex];
        if (!seat.occupied || cardIndex < 0 || cardIndex >= seat.hand.size()) return false;

        StarlampCard card = seat.hand.get(cardIndex);
        if (!isCardPlayable(card)) return false;

        seat.hand.remove(cardIndex);
        discardPile.add(card);
        topWildDisplayColor = null;
        emitSound(SoundCue.CARD_PLAY);

        // Check immediate win FIRST (emptied hand on any card, including wilds!)
        if (seat.hand.isEmpty()) {
            finishMatch(seatIndex, card);
            return true;
        }

        if (seat.isAi) {
            react(seat, StarlampAiPlayer.playRemark(card, seat.hand.size(), pendingDrawStack));
        }
        recordAction(seatIndex, ACTION_PLAY_CARD, card);

        switch (card.kind()) {
            case NUMBER -> {
                activeColor = card.color();
                advanceTurnBy(1);
            }
            case SKIP -> {
                activeColor = card.color();
                int skippedSeat = nextOccupiedSeat(activeSeat, 1);
                int afterSkipped = nextOccupiedSeat(skippedSeat, 1);
                // Focus moves to the skipped player (human OR AI) and holds with countdown before
                // advancing to the next seat so everyone clearly sees who was skipped!
                activeSeat = skippedSeat;
                emitToast(
                        TOAST_SKIP,
                        card.color().primary,
                        seats[skippedSeat].name + " 本轮跳过",
                        "由 " + seat.name + " 打出跳过牌");
                enterHoldBuffer(BufferKind.SKIPPED_HOLD, SKIPPED_HOLD_TICKS, afterSkipped);
            }
            case REVERSE -> {
                activeColor = card.color();
                counterClockwise = !counterClockwise;
                emitToast(
                        TOAST_REVERSE,
                        0xFF7BE8DF,
                        "出牌方向反转",
                        counterClockwise ? "当前流向：逆时针" : "当前流向：顺时针");
                // Always advance to the next player in the new direction (even in 2-player mode)
                enterActionCardBuffer(nextOccupiedSeat(activeSeat, 1));
            }
            case DRAW_TWO -> {
                activeColor = card.color();
                pendingDrawStack += 2;
                emitToast(
                        TOAST_DRAW_TWO,
                        pendingDrawStack >= 4 ? 0xFFC94F49 : card.color().primary,
                        "待补牌 +" + pendingDrawStack,
                        "只能续叠 +2，否则补牌并跳过");
                enterActionCardBuffer(nextOccupiedSeat(activeSeat, 1));
            }
            case WILD_COLOR -> {
                phase = MatchPhase.CHOOSING_COLOR;
                aiThinkTicks = seat.isAi ? 14 : 0;
                markDirty();
            }
            case WILD_WHEEL -> {
                // Next player spins the brass wheel after a brief countdown buffer (clickable to
                // trigger immediately); color is UNLOCKED afterwards!
                activeColor = null;
                int victim = nextOccupiedSeat(activeSeat, 1);
                wheelVictimSeat = victim;
                wheelTargetSector = rng.nextInt(WHEEL_SECTORS.length);
                activeSeat = victim;
                enterInteractiveBuffer(
                        BufferKind.PRE_WHEEL,
                        seats[victim].isAi ? AI_BUFFER_TICKS : PRE_WHEEL_BUFFER_TICKS);
                emitToast(
                        TOAST_WHEEL,
                        0xFFE4C98E,
                        seats[victim].name + " 即将转动转盘",
                        seats[victim].isAi ? "冬驿大转盘蓄力中…" : "点击按钮立即开转，或等待读秒");
            }
            case WILD_STARTIDE -> {
                // Caster is immune; color is UNLOCKED afterwards!
                activeColor = null;
                starTideActive = true;
                starTideCasterSeat = seatIndex;
                emitToast(TOAST_STARTIDE, 0xFF7BE8DF, "星潮降临", "其他玩家回合前判定 · +2 优先");
                advanceTurnBy(1);
            }
        }
        return true;
    }

    /** Completes a WILD_COLOR selection; updates the 3D table card tint & advances turn. */
    public boolean pickWildColor(int seatIndex, CardColor chosen) {
        if (phase != MatchPhase.CHOOSING_COLOR) return false;
        if (seatIndex != activeSeat) return false;
        if (chosen == null || chosen == CardColor.WILD) return false;

        activeColor = chosen;
        topWildDisplayColor = chosen;
        emitToast(
                TOAST_WILD_COLOR,
                chosen.primary,
                "花色切换 · " + chosen.zhName,
                seats[seatIndex].name + " 指定本轮花色");
        emitSound(SoundCue.COLOR_PICK);
        advanceTurnBy(1);
        return true;
    }

    public boolean sendQuickBubble(int seatIndex, String text) {
        if (seatIndex < 0 || seatIndex >= MAX_SEATS || !seats[seatIndex].occupied) return false;
        if (text == null || text.isBlank()) return false;
        String clean = text.trim();
        if (clean.length() > 16) {
            clean = clean.substring(0, 16);
        }
        setBubbleInternal(seatIndex, clean);
        emitSound(SoundCue.BUBBLE_POP);
        markDirty();
        return true;
    }

    // -------------------------------------------------------------------------
    // Core Playability & Resolution Rules
    // -------------------------------------------------------------------------

    public boolean isCardPlayable(StarlampCard card) {
        if (card == null) return false;
        // Under active +2 stack, ONLY another +2 can stack (ordinary wilds cannot block!)
        if (pendingDrawStack > 0) {
            return card.kind() == CardKind.DRAW_TWO;
        }
        // Free color after WILD_WHEEL or WILD_STARTIDE -> any card is playable
        if (activeColor == null) {
            return true;
        }
        if (card.isWild()) {
            return true;
        }
        if (card.color() == activeColor) {
            return true;
        }
        StarlampCard top = topDiscard();
        if (top == null || top.isWild()) {
            return false;
        }
        if (card.kind() == CardKind.NUMBER && top.kind() == CardKind.NUMBER) {
            return card.number() == top.number();
        }
        return card.kind() != CardKind.NUMBER && card.kind() == top.kind();
    }

    public boolean[] playableMaskFor(int seatIndex) {
        Seat s = seats[seatIndex];
        boolean[] mask = new boolean[s.hand.size()];
        if (phase != MatchPhase.PLAYING_TURN || autoDrawPending || seatIndex != activeSeat) {
            return mask;
        }
        for (int i = 0; i < s.hand.size(); i++) {
            mask[i] = isCardPlayable(s.hand.get(i));
        }
        return mask;
    }

    /**
     * Allows the active player to immediately execute a pending PRE_DRAW / PRE_WHEEL / PRE_STARTIDE
     * buffer without waiting for the countdown ring to finish.
     */
    public boolean confirmPendingBuffer(int seatIndex) {
        if (phase != MatchPhase.ACTION_BUFFER) return false;
        if (seatIndex != activeSeat) return false;
        if (bufferKind != BufferKind.PRE_DRAW
                && bufferKind != BufferKind.PRE_WHEEL
                && bufferKind != BufferKind.PRE_STARTIDE) {
            return false;
        }
        phaseTimerTicks = 0;
        resolveActionBuffer();
        return true;
    }

    private void enterActionCardBuffer(int nextSeat) {
        enterHoldBuffer(BufferKind.ACTION_CARD_DELAY, ACTION_CARD_BUFFER_TICKS, nextSeat);
    }

    private void enterHoldBuffer(BufferKind kind, int ticks, int nextSeat) {
        this.phase = MatchPhase.ACTION_BUFFER;
        this.bufferKind = kind;
        this.bufferedNextSeat = nextSeat;
        this.phaseTotalTicks = ticks;
        this.phaseTimerTicks = ticks;
        markDirty();
    }

    private void enterInteractiveBuffer(BufferKind kind, int ticks) {
        this.phase = MatchPhase.ACTION_BUFFER;
        this.bufferKind = kind;
        this.bufferedNextSeat = -1;
        this.phaseTotalTicks = ticks;
        this.phaseTimerTicks = ticks;
        markDirty();
    }

    private void resolveActionBuffer() {
        boolean opening = openingDeal(phase, bufferKind, totalRounds, phaseTotalTicks);
        BufferKind resolved = this.bufferKind;
        int nextSeat = this.bufferedNextSeat;
        this.bufferKind = BufferKind.NONE;
        this.bufferedNextSeat = -1;
        this.phaseTimerTicks = 0;
        this.phaseTotalTicks = 0;

        switch (resolved) {
            case ACTION_CARD_DELAY, SKIPPED_HOLD, POST_DRAW_HOLD -> {
                totalRounds++;
                beginTurnFor(nextSeat >= 0 ? nextSeat : nextOccupiedSeat(activeSeat, 1));
            }
            case TURN_PRE_DELAY -> {
                if (!opening || !beginDrawIfBlocked(activeSeat)) startActivePlayTurn(activeSeat);
            }
            case PRE_DRAW -> executeAutoDrawAndSkip();
            case PRE_WHEEL -> {
                phase = MatchPhase.WHEEL_SPIN;
                phaseTotalTicks = WHEEL_SPIN_TICKS;
                phaseTimerTicks = WHEEL_SPIN_TICKS;
                emitSound(SoundCue.WHEEL_START);
                markDirty();
            }
            case PRE_STARTIDE -> {
                phase = MatchPhase.STARTIDE_SPIN;
                phaseTotalTicks = STARTIDE_SPIN_TICKS;
                phaseTimerTicks = STARTIDE_SPIN_TICKS;
                emitSound(SoundCue.WHEEL_START);
                markDirty();
            }
            default -> startActivePlayTurn(activeSeat);
        }
    }

    private void beginTurnFor(int seatIndex) {
        activeSeat = seatIndex;
        autoDrawPending = false;
        aiThinkTicks = 0;

        // A tide hit skips a seat. Never let it pass an outstanding +2 to the wrong player.
        // The tide stays active and resumes on the next eligible ordinary turn.
        if (pendingDrawStack == 0 && starTideActive && seatIndex != starTideCasterSeat) {
            starTideTargetSeat = seatIndex;
            starTideOutcomeDanger = rng.nextBoolean();
            enterInteractiveBuffer(
                    BufferKind.PRE_STARTIDE,
                    seats[seatIndex].isAi ? AI_BUFFER_TICKS : PRE_STARTIDE_BUFFER_TICKS);
            emitToast(
                    TOAST_STARTIDE,
                    0xFF7BE8DF,
                    seats[seatIndex].name + " 即将星潮判定",
                    seats[seatIndex].isAi ? "50% 安全 / 危险判定即将开启" : "点击按钮立即判定，或等待读秒");
            return;
        }

        enterNormalTurnPlayableCheck(seatIndex);
    }

    private void enterNormalTurnPlayableCheck(int seatIndex) {
        if (!beginDrawIfBlocked(seatIndex)) {
            enterInteractiveBuffer(BufferKind.TURN_PRE_DELAY, TURN_PRE_BUFFER_TICKS);
        }
    }

    private boolean beginDrawIfBlocked(int seatIndex) {
        Seat s = seats[seatIndex];
        boolean hasAnyPlayable = false;
        for (StarlampCard c : s.hand) {
            if (isCardPlayable(c)) {
                hasAnyPlayable = true;
                break;
            }
        }
        if (!hasAnyPlayable) {
            // Strict rule: no manual draw — clear pre-draw countdown buffer with clickable
            // instant-execute button for humans!
            int drawCount = pendingDrawStack > 0 ? pendingDrawStack : 1;
            enterInteractiveBuffer(BufferKind.PRE_DRAW, s.isAi ? AI_BUFFER_TICKS : AUTO_DRAW_TICKS);
            emitToast(
                    TOAST_AUTO_DRAW,
                    drawCount >= 2 ? 0xFFD99A2E : 0xFF9AB6B9,
                    s.name + (drawCount >= 2 ? (" 即将补牌 +" + drawCount) : " 无牌可出 · 即将摸牌"),
                    s.isAi ? "等待读秒自动补牌并跳过" : "点击按钮立即摸牌，或等待读秒自动执行");
            return true;
        }
        return false;
    }

    private void startActivePlayTurn(int seatIndex) {
        phase = MatchPhase.PLAYING_TURN;
        autoDrawPending = false;
        Seat s = seats[seatIndex];
        if (s.isAi) {
            aiThinkTicks =
                    AI_THINK_MIN_TICKS + rng.nextInt(AI_THINK_MAX_TICKS - AI_THINK_MIN_TICKS + 1);
        }
        markDirty();
    }

    private void executeAutoDrawAndSkip() {
        autoDrawPending = false;
        int drawCount = pendingDrawStack > 0 ? pendingDrawStack : 1;
        int drawerSeat = activeSeat;
        Seat s = seats[drawerSeat];
        for (int i = 0; i < drawCount; i++) {
            s.hand.add(drawOneFromPile());
        }
        sortHand(s);
        pendingDrawStack = 0;
        recordAction(drawerSeat, ACTION_DRAW_CARD, null);
        emitToast(
                TOAST_AUTO_DRAW,
                drawCount >= 2 ? 0xFFD99A2E : 0xFF9AB6B9,
                s.name + (drawCount >= 2 ? (" 补牌 +" + drawCount) : " 自动摸牌 +1"),
                drawCount >= 2 ? "叠加已结清 · 本回合跳过" : "无牌可出 · 本回合跳过");
        emitSound(SoundCue.CARD_DRAW);
        react(s, drawCount == 1 ? Remark.DRAW_ONE : Remark.PAY_STACK);
        // Stay briefly on the drawer (human OR AI) with countdown so they see the drawn cards land
        // before passing to the next player!
        enterHoldBuffer(
                BufferKind.POST_DRAW_HOLD, POST_DRAW_HOLD_TICKS, nextOccupiedSeat(drawerSeat, 1));
    }

    private void resolveWheelSpin() {
        int penalty = WHEEL_SECTORS[wheelTargetSector];
        Seat victim = seats[wheelVictimSeat];
        emitSound(SoundCue.WHEEL_STOP);
        if (penalty > 0) {
            for (int i = 0; i < penalty; i++) {
                victim.hand.add(drawOneFromPile());
            }
            sortHand(victim);
            victim.wheelTotalDrawn += penalty;
            recordAction(wheelVictimSeat, ACTION_DRAW_CARD, null);
            emitToast(
                    TOAST_WHEEL,
                    penalty >= 4 ? 0xFFC94F49 : 0xFFD99A2E,
                    victim.name + " 转盘 +" + penalty,
                    "补牌并跳过本回合 · 不锁色");
            emitSound(SoundCue.CARD_DRAW);
            react(victim, Remark.WHEEL_DRAW);
            // Hold briefly on victim after drawing before passing turn (activeColor stays null!)
            enterHoldBuffer(
                    BufferKind.POST_DRAW_HOLD,
                    POST_DRAW_HOLD_TICKS,
                    nextOccupiedSeat(wheelVictimSeat, 1));
        } else {
            react(victim, Remark.WHEEL_ZERO);
            emitToast(TOAST_WHEEL, 0xFF3E8C68, victim.name + " 转盘 +0", "无需补牌 · 跳过本回合");
            enterHoldBuffer(
                    BufferKind.SKIPPED_HOLD,
                    SKIPPED_HOLD_TICKS,
                    nextOccupiedSeat(wheelVictimSeat, 1));
        }
    }

    private void resolveStarTideSpin() {
        Seat target = seats[starTideTargetSeat];
        if (starTideOutcomeDanger) {
            // Hit by Star Tide -> +4 cards, Star Tide ends, brief post-draw hold on target, then
            // advance!
            starTideActive = false;
            starTideCasterSeat = -1;
            for (int i = 0; i < 4; i++) {
                target.hand.add(drawOneFromPile());
            }
            sortHand(target);
            target.starTideHits++;
            recordAction(starTideTargetSeat, ACTION_DRAW_CARD, null);
            emitToast(TOAST_STARTIDE, 0xFFC94F49, target.name + " 星潮命中 +4", "补牌 4 张并跳过本回合");
            emitSound(SoundCue.STARTIDE_HIT);
            react(target, Remark.TIDE_HIT);
            enterHoldBuffer(
                    BufferKind.POST_DRAW_HOLD,
                    POST_DRAW_HOLD_TICKS,
                    nextOccupiedSeat(starTideTargetSeat, 1));
        } else {
            // Safe! Star Tide continues to the next player after this turn
            target.starTideDodges++;
            react(target, Remark.TIDE_SAFE);
            emitToast(TOAST_STARTIDE, 0xFF3E8C68, target.name + " 星潮安全", "躲过一劫 · 星潮继续顺延");
            emitSound(SoundCue.STARTIDE_SAFE);
            enterNormalTurnPlayableCheck(starTideTargetSeat);
        }
    }

    private void executeAiPlay() {
        Seat s = seats[activeSeat];
        boolean[] mask = playableMaskFor(activeSeat);
        int nextSeat = nextOccupiedSeat(activeSeat, 1);
        int chosen =
                StarlampAiPlayer.chooseCardIndex(
                        s.hand,
                        mask,
                        activeColor,
                        pendingDrawStack,
                        seats[nextSeat].hand.size(),
                        starTideActive,
                        rng);
        if (chosen >= 0) {
            playCard(activeSeat, chosen);
        } else {
            executeAutoDrawAndSkip();
        }
    }

    private void advanceTurnBy(int steps) {
        totalRounds++;
        int next = nextOccupiedSeat(activeSeat, steps);
        beginTurnFor(next);
    }

    private void finishMatch(int winner, StarlampCard finalCard) {
        this.phase = MatchPhase.FINISHED;
        this.winnerSeat = winner;
        this.winningCard = finalCard;
        this.pendingDrawStack = 0;
        this.starTideActive = false;
        this.starTideCasterSeat = -1;
        this.autoDrawPending = false;
        this.bufferKind = BufferKind.NONE;
        this.bufferedNextSeat = -1;
        this.phaseTimerTicks = 0;
        UUID matchId = this.currentMatchId != null ? this.currentMatchId : UUID.randomUUID();
        Seat winnerObj = (winner >= 0 && winner < MAX_SEATS) ? seats[winner] : null;
        int finishingHumans = 0;
        for (Seat s : seats) {
            if (s.occupied
                    && !s.isAi
                    && s.playerUuid != null
                    && matchInitialHumans.contains(s.playerUuid)
                    && !matchAbandonedHumans.contains(s.playerUuid)) {
                finishingHumans++;
            }
        }
        boolean winnerIsReal =
                winnerObj != null
                        && winnerObj.occupied
                        && !winnerObj.isAi
                        && winnerObj.playerUuid != null
                        && matchInitialHumans.contains(winnerObj.playerUuid)
                        && !matchAbandonedHumans.contains(winnerObj.playerUuid);
        boolean qualified = winnerIsReal && matchInitialHumans.size() >= 2 && finishingHumans >= 2;
        this.pendingOutcome =
                new MatchOutcome(
                        matchId,
                        winnerIsReal ? winnerObj.playerUuid : null,
                        winnerObj != null ? winnerObj.name : "",
                        matchInitialHumans.size(),
                        finishingHumans,
                        qualified);
        this.currentMatchId = null;
        recordAction(winner, ACTION_WIN, finalCard);
        emitSound(SoundCue.MATCH_WIN);
        markDirty();
    }

    // -------------------------------------------------------------------------
    // Deck & Seat Helpers
    // -------------------------------------------------------------------------

    private void buildFreshDeck() {
        drawPile.clear();
        for (CardColor suit : CardColor.SUITS) {
            drawPile.add(StarlampCard.number(suit, 0));
            for (int n = 1; n <= 9; n++) {
                drawPile.add(StarlampCard.number(suit, n));
                drawPile.add(StarlampCard.number(suit, n));
            }
            for (int copy = 0; copy < 2; copy++) {
                drawPile.add(StarlampCard.action(suit, CardKind.SKIP));
                drawPile.add(StarlampCard.action(suit, CardKind.REVERSE));
                drawPile.add(StarlampCard.action(suit, CardKind.DRAW_TWO));
            }
        }
        for (int copy = 0; copy < 4; copy++) {
            drawPile.add(StarlampCard.wild(CardKind.WILD_COLOR));
            drawPile.add(StarlampCard.wild(CardKind.WILD_WHEEL));
            drawPile.add(StarlampCard.wild(CardKind.WILD_STARTIDE));
        }
        Collections.shuffle(drawPile, rng);
    }

    private StarlampCard drawOneFromPile() {
        if (drawPile.isEmpty()) {
            reshuffleDiscardIntoDraw();
        }
        if (drawPile.isEmpty()) {
            buildFreshDeck();
        }
        return drawPile.remove(drawPile.size() - 1);
    }

    private void reshuffleDiscardIntoDraw() {
        if (discardPile.size() <= 1) return;
        StarlampCard top = discardPile.remove(discardPile.size() - 1);
        drawPile.addAll(discardPile);
        discardPile.clear();
        discardPile.add(top);
        Collections.shuffle(drawPile, rng);
    }

    public int nextOccupiedSeat(int fromSeat, int steps) {
        int dir = counterClockwise ? -1 : 1;
        int cur = fromSeat;
        int remaining = steps;
        int guard = 0;
        while (remaining > 0 && guard < 16) {
            cur = Math.floorMod(cur + dir, MAX_SEATS);
            if (seats[cur].occupied) {
                remaining--;
            }
            guard++;
        }
        return cur;
    }

    private int randomOccupiedSeat(int playerCount) {
        // Draw among occupied seats directly. Walking forward from an empty seat biases its
        // neighbor.
        int pick = rng.nextInt(playerCount);
        for (Seat seat : seats) {
            if (!seat.occupied) continue;
            if (pick == 0) return seat.index;
            pick--;
        }
        throw new IllegalStateException("Seat count changed while starting the match");
    }

    private void reassignHost() {
        if (hostSeat >= 0 && seats[hostSeat].occupied && !seats[hostSeat].isAi) {
            return;
        }
        hostSeat = -1;
        for (int i = 0; i < MAX_SEATS; i++) {
            if (seats[i].occupied && !seats[i].isAi) {
                hostSeat = i;
                return;
            }
        }
    }

    private int pickUnusedAiIndex() {
        for (int i = 0; i < StarlampAiPlayer.AI_NAMES.length; i++) {
            int idx = Math.floorMod(nextAiNameCursor + i, StarlampAiPlayer.AI_NAMES.length);
            String candidate = StarlampAiPlayer.AI_NAMES[idx];
            boolean used = false;
            for (Seat s : seats) {
                if (s.occupied && candidate.equals(s.name)) {
                    used = true;
                    break;
                }
            }
            if (!used) {
                nextAiNameCursor = Math.floorMod(idx + 1, StarlampAiPlayer.AI_NAMES.length);
                return idx;
            }
        }
        return 0;
    }

    private void react(Seat seat, Remark event) {
        if (!seat.isAi) return;
        String line = event.pick(chatter, seat.lastAiLine);
        if (line == null) {
            // A previous hand-size or action remark may no longer be true.
            seat.bubbleText = "";
            seat.bubbleTicksLeft = 0;
            return;
        }
        seat.lastAiLine = line;
        setBubbleInternal(seat.index, line);
    }

    private void setBubbleInternal(int seatIndex, String text) {
        seats[seatIndex].bubbleText = text;
        seats[seatIndex].bubbleTicksLeft = BUBBLE_DURATION_TICKS;
    }

    private static void sortHand(Seat seat) {
        seat.hand.sort(StarlampCard.HAND_ORDER);
    }

    private void recordAction(int seat, int type, @Nullable StarlampCard card) {
        this.lastActionSeq++;
        this.lastActionSeat = seat;
        this.lastActionType = type;
        this.lastActionCard = card;
    }

    private void clearActionTelemetry() {
        this.lastActionSeat = -1;
        this.lastActionType = ACTION_NONE;
        this.lastActionCard = null;
    }

    private void emitSound(SoundCue cue) {
        this.lastSoundCue = cue;
        this.eventSequence++;
    }

    private void markDirty() {
        this.dirty = true;
    }

    public boolean consumeDirty() {
        boolean was = dirty;
        dirty = false;
        return was;
    }

    /** Consumes the most recently completed match outcome once (idempotent per match). */
    @Nullable
    public MatchOutcome consumeCompletedMatch() {
        MatchOutcome out = pendingOutcome;
        pendingOutcome = null;
        return out;
    }

    // -------------------------------------------------------------------------
    // Public Getters & Chronicle Rankings
    // -------------------------------------------------------------------------

    public Seat seat(int index) {
        return seats[index];
    }

    public int occupiedCount() {
        int n = 0;
        for (Seat s : seats) if (s.occupied) n++;
        return n;
    }

    public int humanCount() {
        int n = 0;
        for (Seat s : seats) if (s.occupied && !s.isAi) n++;
        return n;
    }

    public MatchPhase phase() {
        return phase;
    }

    public BufferKind bufferKind() {
        return bufferKind;
    }

    public int hostSeat() {
        return hostSeat;
    }

    public int activeSeat() {
        return activeSeat;
    }

    public boolean counterClockwise() {
        return counterClockwise;
    }

    public CardColor activeColor() {
        return activeColor;
    }

    public CardColor topWildDisplayColor() {
        return topWildDisplayColor;
    }

    public StarlampCard topDiscard() {
        return discardPile.isEmpty() ? null : discardPile.get(discardPile.size() - 1);
    }

    public int pendingDrawStack() {
        return pendingDrawStack;
    }

    public boolean starTideActive() {
        return starTideActive;
    }

    public int starTideCasterSeat() {
        return starTideCasterSeat;
    }

    public int phaseTimerTicks() {
        return phaseTimerTicks;
    }

    public int phaseTotalTicks() {
        return phaseTotalTicks;
    }

    public int wheelTargetSector() {
        return wheelTargetSector;
    }

    public boolean starTideOutcomeDanger() {
        return starTideOutcomeDanger;
    }

    public int totalRounds() {
        return totalRounds;
    }

    public int matchElapsedSeconds() {
        return matchElapsedTicks / 20;
    }

    public int winnerSeat() {
        return winnerSeat;
    }

    public StarlampCard winningCard() {
        return winningCard;
    }

    public int eventSequence() {
        return eventSequence;
    }

    public SoundCue lastSoundCue() {
        return lastSoundCue;
    }

    public int lastActionSeq() {
        return lastActionSeq;
    }

    public int lastActionSeat() {
        return lastActionSeat;
    }

    public int lastActionType() {
        return lastActionType;
    }

    private void emitToast(int kind, int accentArgb, String title, String detail) {
        this.lastToastSeq++;
        this.lastToastKind = kind;
        this.lastToastAccent = accentArgb;
        this.lastToastTitle = title == null ? "" : title;
        this.lastToastDetail = detail == null ? "" : detail;
    }

    @Nullable
    public StarlampCard lastActionCard() {
        return lastActionCard;
    }

    public int lastToastSeq() {
        return lastToastSeq;
    }

    public int lastToastKind() {
        return lastToastKind;
    }

    public int lastToastAccent() {
        return lastToastAccent;
    }

    public String lastToastTitle() {
        return lastToastTitle;
    }

    public String lastToastDetail() {
        return lastToastDetail;
    }

    public List<RankSummary> buildRankings() {
        List<Seat> occupied = new ArrayList<>();
        for (Seat s : seats) {
            if (s.occupied) occupied.add(s);
        }
        occupied.sort(
                Comparator.comparingInt((Seat s) -> s.index == winnerSeat ? -1 : s.hand.size())
                        .thenComparingInt(s -> s.index));

        List<RankSummary> list = new ArrayList<>(occupied.size());
        for (int i = 0; i < occupied.size(); i++) {
            Seat s = occupied.get(i);
            String note;
            if (s.index == winnerSeat) {
                note = "本局胜出 · 率先清空全部手牌";
            } else if (s.starTideHits > 0) {
                note = "本局遭遇星潮补牌 +" + (s.starTideHits * 4);
            } else if (s.wheelTotalDrawn > 0) {
                note = "触发转盘累计补牌 +" + s.wheelTotalDrawn;
            } else if (s.starTideDodges > 0) {
                note = "本局躲过 " + s.starTideDodges + " 次星潮判定";
            } else if (s.hand.size() <= 2) {
                note = "仅差 " + s.hand.size() + " 张 · 惜败收尾";
            } else {
                note = "稳步出牌 · 终盘余 " + s.hand.size() + " 张";
            }
            list.add(
                    new RankSummary(
                            i + 1,
                            s.index,
                            s.name,
                            s.index == hostSeat,
                            s.isAi,
                            s.playerUuid,
                            s.avatarVariant,
                            s.hand.size(),
                            note));
        }
        return list;
    }

    /** Test-only helper to force a deterministic top card and seat hands in unit verification. */
    public void debugSetupTurn(
            int activeSeatIndex,
            StarlampCard topCard,
            CardColor currentActiveColor,
            List<StarlampCard> seat0Hand,
            List<StarlampCard> seat1Hand) {
        this.phase = MatchPhase.PLAYING_TURN;
        this.activeSeat = activeSeatIndex;
        this.discardPile.clear();
        this.discardPile.add(topCard);
        this.activeColor = currentActiveColor;
        this.topWildDisplayColor = null;
        this.pendingDrawStack = 0;
        this.starTideActive = false;
        this.starTideCasterSeat = -1;
        this.autoDrawPending = false;
        this.bufferKind = BufferKind.NONE;
        this.bufferedNextSeat = -1;
        this.phaseTimerTicks = 0;
        this.phaseTotalTicks = 0;
        if (seat0Hand != null) {
            seats[0].hand.clear();
            seats[0].hand.addAll(seat0Hand);
        }
        if (seat1Hand != null) {
            seats[1].hand.clear();
            seats[1].hand.addAll(seat1Hand);
        }
    }
}

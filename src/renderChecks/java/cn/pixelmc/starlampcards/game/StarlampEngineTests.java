/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.game;

import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;
import cn.pixelmc.starlampcards.game.StarlampCard.CardKind;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.BufferKind;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.MatchPhase;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** Comprehensive rule & simulation test suite for StarlampMatchEngine. */
public final class StarlampEngineTests {
    public static void main(String[] args) {
        testStartAndCounterClockwise();
        testStrictHandSortingOrder();
        testTwoAndThreePlayerLobbyAndMatchIntegrity();
        testActionTelemetryOnPlayDrawAndWin();
        testDrawTwoStackingAndNoWildBlock();
        testAutoDrawAndSkipWhenStuck();
        testWildColorTintAndSelection();
        testWheelAlwaysSkips();
        testWildStarTideImmunityAndPersistence();
        testReverseInTwoPlayersAdvancesToOpponent();
        testTenFullRandomMatchesNeverDeadlock();
        System.out.println("ALL STARLAMP ENGINE TESTS PASSED (11/11)!");
    }

    private static void drainBuffersToPlayable(StarlampMatchEngine eng) {
        int guard = 0;
        while (eng.phase() == MatchPhase.ACTION_BUFFER && guard++ < 200) {
            eng.tick();
        }
    }

    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Test failed: " + msg);
    }

    private static void checkSorted(List<StarlampCard> hand, String context) {
        for (int i = 1; i < hand.size(); i++) {
            StarlampCard prev = hand.get(i - 1);
            StarlampCard curr = hand.get(i);
            check(
                    StarlampCard.HAND_ORDER.compare(prev, curr) <= 0,
                    context + ": out of order at " + (i - 1) + " (" + prev + " > " + curr + ")");
        }
    }

    private static void testStartAndCounterClockwise() {
        StarlampMatchEngine eng = new StarlampMatchEngine(new Random(42));
        UUID p0 = UUID.randomUUID();
        UUID p1 = UUID.randomUUID();
        check(eng.joinHuman(p0, "Host", 0) == 0, "Host joins seat 0");
        check(eng.joinHuman(p1, "Guest", 1) == 1, "Guest joins seat 1");
        check(eng.addAiAtSeat(0, 2), "Host adds AI at seat 2");
        check(eng.addAiAtSeat(0, 3), "Host adds AI at seat 3");
        check(eng.startMatch(0), "Match starts");
        check(eng.counterClockwise(), "Default turn order must be CCW");
        for (int i = 0; i < 4; i++) {
            check(eng.seat(i).hand.size() == 7, "Every player starts with 7 cards");
        }
        check(eng.nextOccupiedSeat(0, 1) == 3, "CCW from N(0) goes to W(3)");
        check(eng.nextOccupiedSeat(3, 1) == 2, "CCW from W(3) goes to S(2)");
    }

    private static void testStrictHandSortingOrder() {
        // 1. Canonical comparator check: Red -> Blue -> Yellow -> Green -> Wild;
        //    0..9 left of SKIP -> REVERSE -> DRAW_TWO; Wild: COLOR -> WHEEL -> STARTIDE
        List<StarlampCard> expected = new ArrayList<>();
        for (CardColor suit :
                List.of(CardColor.CRIMSON, CardColor.FROST, CardColor.AMBER, CardColor.PINE)) {
            for (int n = 0; n <= 9; n++) {
                expected.add(StarlampCard.number(suit, n));
            }
            expected.add(StarlampCard.action(suit, CardKind.SKIP));
            expected.add(StarlampCard.action(suit, CardKind.REVERSE));
            expected.add(StarlampCard.action(suit, CardKind.DRAW_TWO));
        }
        expected.add(StarlampCard.wild(CardKind.WILD_COLOR));
        expected.add(StarlampCard.wild(CardKind.WILD_WHEEL));
        expected.add(StarlampCard.wild(CardKind.WILD_STARTIDE));

        List<StarlampCard> shuffled = new ArrayList<>(expected);
        Collections.shuffle(shuffled, new Random(2026));
        shuffled.sort(StarlampCard.HAND_ORDER);
        check(shuffled.equals(expected), "StarlampCard.HAND_ORDER must match exact canonical spec");

        // 2. Auto-sort on initial deal
        StarlampMatchEngine eng = new StarlampMatchEngine(new Random(55));
        eng.joinHuman(UUID.randomUUID(), "Host", 0);
        eng.addAiAtSeat(0, 1);
        check(eng.startMatch(0), "Match starts");
        checkSorted(eng.seat(0).hand, "Initial deal seat 0");
        checkSorted(eng.seat(1).hand, "Initial deal seat 1");

        // 3. Auto-sort after auto-draw / +2 stack draw
        eng.debugSetupTurn(
                0,
                StarlampCard.number(CardColor.FROST, 5),
                CardColor.FROST,
                List.of(
                        StarlampCard.action(CardColor.FROST, CardKind.DRAW_TWO),
                        StarlampCard.number(CardColor.CRIMSON, 1)),
                List.of(
                        StarlampCard.wild(CardKind.WILD_STARTIDE),
                        StarlampCard.number(CardColor.PINE, 9),
                        StarlampCard.number(CardColor.CRIMSON, 0)));
        check(eng.playCard(0, 0), "Seat 0 plays +2");
        for (int t = 0;
                t
                        < StarlampMatchEngine.ACTION_CARD_BUFFER_TICKS
                                + StarlampMatchEngine.AUTO_DRAW_TICKS
                                + 4;
                t++) {
            eng.tick();
        }
        checkSorted(eng.seat(1).hand, "After +2 draw seat 1");

        // 4. Auto-sort after wheel penalty draw
        boolean checkedWheel = false;
        for (int seed = 1; seed <= 40 && !checkedWheel; seed++) {
            StarlampMatchEngine wEng = new StarlampMatchEngine(new Random(seed));
            wEng.joinHuman(UUID.randomUUID(), "A", 0);
            wEng.joinHuman(UUID.randomUUID(), "B", 1);
            wEng.startMatch(0);
            wEng.debugSetupTurn(
                    0,
                    StarlampCard.number(CardColor.CRIMSON, 3),
                    CardColor.CRIMSON,
                    List.of(
                            StarlampCard.wild(CardKind.WILD_WHEEL),
                            StarlampCard.number(CardColor.AMBER, 8)),
                    List.of(
                            StarlampCard.wild(CardKind.WILD_STARTIDE),
                            StarlampCard.number(CardColor.CRIMSON, 1)));
            check(wEng.playCard(0, 0), "Plays WILD_WHEEL");
            int penalty = StarlampMatchEngine.WHEEL_SECTORS[wEng.wheelTargetSector()];
            for (int t = 0;
                    t
                            < StarlampMatchEngine.PRE_WHEEL_BUFFER_TICKS
                                    + StarlampMatchEngine.WHEEL_SPIN_TICKS
                                    + 4;
                    t++) {
                wEng.tick();
            }
            if (penalty > 0) {
                checkedWheel = true;
                checkSorted(wEng.seat(1).hand, "After wheel draw seat 1");
            }
        }
        check(checkedWheel, "Verified sorting after wheel penalty draw");

        // 5. Auto-sort after Star Tide +4 draw
        boolean checkedTide = false;
        for (int seed = 1; seed <= 40 && !checkedTide; seed++) {
            StarlampMatchEngine sEng = new StarlampMatchEngine(new Random(seed));
            sEng.joinHuman(UUID.randomUUID(), "A", 0);
            sEng.joinHuman(UUID.randomUUID(), "B", 1);
            sEng.startMatch(0);
            sEng.debugSetupTurn(
                    0,
                    StarlampCard.number(CardColor.FROST, 3),
                    CardColor.FROST,
                    List.of(
                            StarlampCard.wild(CardKind.WILD_STARTIDE),
                            StarlampCard.number(CardColor.PINE, 5)),
                    List.of(
                            StarlampCard.wild(CardKind.WILD_WHEEL),
                            StarlampCard.number(CardColor.CRIMSON, 2)));
            check(sEng.playCard(0, 0), "Plays WILD_STARTIDE");
            boolean danger = sEng.starTideOutcomeDanger();
            for (int t = 0;
                    t
                            < StarlampMatchEngine.PRE_STARTIDE_BUFFER_TICKS
                                    + StarlampMatchEngine.STARTIDE_SPIN_TICKS
                                    + 4;
                    t++) {
                sEng.tick();
            }
            if (danger) {
                checkedTide = true;
                checkSorted(sEng.seat(1).hand, "After Star Tide +4 draw seat 1");
            }
        }
        check(checkedTide, "Verified sorting after Star Tide +4 draw");
    }

    private static void testTwoAndThreePlayerLobbyAndMatchIntegrity() {
        // Pure 2-player match: 1 human + 1 AI
        StarlampMatchEngine eng2 = new StarlampMatchEngine(new Random(202));
        UUID host = UUID.randomUUID();
        check(eng2.joinHuman(host, "Host", 0) == 0, "Host joins seat 0");
        check(!eng2.startMatch(0), "Cannot start with only 1 player");
        check(eng2.addAiAtSeat(0, 2), "Add 1 AI at seat 2");
        check(eng2.occupiedCount() == 2, "Adding 1 AI must result in strictly 2 occupied seats");
        check(!eng2.seat(1).occupied && !eng2.seat(3).occupied, "Unassigned seats stay empty");
        check(!eng2.addAiAtSeat(0, 2), "Duplicate add at same occupied seat rejected");
        check(!eng2.addAiAtSeat(2, 1), "Non-host cannot add AI");
        check(eng2.startMatch(0), "Pure 2-player match starts");
        check(eng2.occupiedCount() == 2, "Start match never auto-fills empty seats");
        check(
                eng2.seat(0).hand.size() == 7 && eng2.seat(2).hand.size() == 7,
                "Occupied seats get 7 cards");
        check(
                eng2.seat(1).hand.isEmpty() && eng2.seat(3).hand.isEmpty(),
                "Empty seats receive 0 cards");

        runSimulatedHostToFinish(eng2, 0);
        check(eng2.phase() == MatchPhase.FINISHED, "2P match finishes cleanly");
        check(eng2.buildRankings().size() == 2, "2P rankings contain strictly 2 players");
        check(!eng2.seat(1).occupied && !eng2.seat(3).occupied, "Empty seats remain untouched");

        // Pure 3-player match: 1 human + 2 AI (with add/remove verification)
        StarlampMatchEngine eng3 = new StarlampMatchEngine(new Random(303));
        check(eng3.joinHuman(host, "Host", 0) == 0, "Host joins seat 0");
        check(eng3.addAiAtSeat(0, 1), "Add AI #1 at seat 1");
        check(eng3.occupiedCount() == 2, "Now 2 seats occupied");
        check(eng3.addAiAtSeat(0, 3), "Add AI #2 at seat 3");
        check(eng3.occupiedCount() == 3, "Now 3 seats occupied");
        check(eng3.removeAiAtSeat(0, 1), "Remove AI #1");
        check(eng3.occupiedCount() == 2 && !eng3.seat(1).occupied, "Strictly 1 AI removed");
        check(eng3.addAiAtSeat(0, 1), "Re-add AI #1 at seat 1");
        check(eng3.occupiedCount() == 3 && !eng3.seat(2).occupied, "Pure 3P setup ready");
        check(eng3.startMatch(0), "Pure 3-player match starts");
        check(!eng3.seat(2).occupied && eng3.seat(2).hand.isEmpty(), "Seat 2 stays empty");

        runSimulatedHostToFinish(eng3, 0);
        check(eng3.phase() == MatchPhase.FINISHED, "3P match finishes cleanly");
        check(eng3.buildRankings().size() == 3, "3P rankings contain strictly 3 players");
        check(!eng3.seat(2).occupied, "Empty seat 2 stays unoccupied");
    }

    private static void testActionTelemetryOnPlayDrawAndWin() {
        StarlampMatchEngine eng = new StarlampMatchEngine(new Random(404));
        eng.joinHuman(UUID.randomUUID(), "A", 0);
        eng.joinHuman(UUID.randomUUID(), "B", 1);
        check(eng.startMatch(0), "Match starts");
        check(
                eng.lastActionType() == StarlampMatchEngine.ACTION_NONE,
                "Fresh match starts with ACTION_NONE");

        StarlampCard red4 = StarlampCard.number(CardColor.CRIMSON, 4);
        StarlampCard red2 = StarlampCard.number(CardColor.CRIMSON, 2);
        eng.debugSetupTurn(
                0,
                StarlampCard.number(CardColor.CRIMSON, 9),
                CardColor.CRIMSON,
                List.of(red4, red2),
                List.of(
                        StarlampCard.number(CardColor.PINE, 1),
                        StarlampCard.number(CardColor.FROST, 3)));

        int seq0 = eng.lastActionSeq();
        check(eng.playCard(0, 0), "Seat 0 plays Crimson 4");
        check(eng.lastActionSeq() == seq0 + 1, "PLAY_CARD increments lastActionSeq");
        check(eng.lastActionSeat() == 0, "PLAY_CARD records seat 0");
        check(
                eng.lastActionType() == StarlampMatchEngine.ACTION_PLAY_CARD,
                "PLAY_CARD records type=1");
        check(red4.equals(eng.lastActionCard()), "PLAY_CARD records played card");

        // Seat 1 has no legal card -> enters PRE_DRAW buffer -> auto-draw 1 card on timeout
        int seq1 = eng.lastActionSeq();
        check(eng.phase() == MatchPhase.ACTION_BUFFER, "Enters ACTION_BUFFER before draw");
        check(eng.bufferKind() == BufferKind.PRE_DRAW, "BufferKind is PRE_DRAW");
        for (int t = 0; t < StarlampMatchEngine.AUTO_DRAW_TICKS + 2; t++) eng.tick();
        check(eng.lastActionSeq() == seq1 + 1, "DRAW_CARD increments lastActionSeq");
        check(eng.lastActionSeat() == 1, "DRAW_CARD records drawer seat 1");
        check(
                eng.lastActionType() == StarlampMatchEngine.ACTION_DRAW_CARD,
                "DRAW_CARD records type=2");
        check(eng.lastActionCard() == null, "DRAW_CARD never leaks drawn private card");

        // Drain Seat 0's TURN_PRE_DELAY buffer before playing final card
        drainBuffersToPlayable(eng);
        // Seat 0 plays final card red2 -> WIN
        int seq2 = eng.lastActionSeq();
        check(eng.playCard(0, 0), "Seat 0 plays last card and wins");
        check(eng.lastActionSeq() == seq2 + 1, "WIN increments lastActionSeq");
        check(eng.lastActionSeat() == 0, "WIN records winner seat 0");
        check(eng.lastActionType() == StarlampMatchEngine.ACTION_WIN, "WIN records type=3");
        check(red2.equals(eng.lastActionCard()), "WIN records winning card");

        // Rematch keeps seq monotonic and resets action type to NONE
        int seqWin = eng.lastActionSeq();
        check(eng.startMatch(0), "Rematch starts");
        check(eng.lastActionSeq() >= seqWin, "lastActionSeq stays monotonic across rematches");
        check(
                eng.lastActionType() == StarlampMatchEngine.ACTION_NONE,
                "Action type clears to NONE on rematch");
    }

    private static void runSimulatedHostToFinish(StarlampMatchEngine eng, int hostSeat) {
        int ticks = 0;
        while (eng.phase() != MatchPhase.FINISHED && ticks < 25000) {
            if (eng.activeSeat() == hostSeat) {
                if (eng.phase() == MatchPhase.CHOOSING_COLOR) {
                    eng.pickWildColor(
                            hostSeat,
                            StarlampAiPlayer.chooseWildColor(
                                    eng.seat(hostSeat).hand, new Random(ticks)));
                } else if (eng.phase() == MatchPhase.PLAYING_TURN) {
                    boolean[] mask = eng.playableMaskFor(hostSeat);
                    int next = eng.nextOccupiedSeat(hostSeat, 1);
                    int pick =
                            StarlampAiPlayer.chooseCardIndex(
                                    eng.seat(hostSeat).hand,
                                    mask,
                                    eng.activeColor(),
                                    eng.pendingDrawStack(),
                                    eng.seat(next).hand.size(),
                                    eng.starTideActive(),
                                    new Random(ticks));
                    if (pick >= 0) eng.playCard(hostSeat, pick);
                }
            }
            eng.tick();
            ticks++;
        }
    }

    private static void testDrawTwoStackingAndNoWildBlock() {
        StarlampMatchEngine eng = new StarlampMatchEngine(new Random(7));
        UUID p0 = UUID.randomUUID();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        eng.joinHuman(p0, "A", 0);
        eng.joinHuman(p1, "B", 1);
        eng.joinHuman(p2, "C", 2);
        eng.startMatch(0);

        // CCW order for seats {0, 1, 2}: 0 -> 2 -> 1 -> 0
        eng.debugSetupTurn(
                0,
                StarlampCard.number(CardColor.FROST, 5),
                CardColor.FROST,
                List.of(
                        StarlampCard.action(CardColor.FROST, CardKind.DRAW_TWO),
                        StarlampCard.number(CardColor.CRIMSON, 1)),
                List.of(
                        StarlampCard.wild(CardKind.WILD_COLOR),
                        StarlampCard.number(CardColor.FROST, 2)));
        eng.seat(2).hand.clear();
        eng.seat(2).hand.add(StarlampCard.action(CardColor.AMBER, CardKind.DRAW_TWO));
        eng.seat(2).hand.add(StarlampCard.number(CardColor.PINE, 3));

        // Seat 0 plays Frost +2 -> ACTION_CARD_DELAY buffer -> Seat 2 TURN_PRE_DELAY ->
        // activeSeat=2
        check(eng.playCard(0, 0), "Seat 0 plays Frost +2");
        check(eng.pendingDrawStack() == 2, "Pending stack should be 2");
        check(eng.bufferKind() == BufferKind.ACTION_CARD_DELAY, "+2 enters ACTION_CARD_DELAY");
        drainBuffersToPlayable(eng);
        check(eng.activeSeat() == 2, "CCW next after 0 is 2");

        // Seat 2 stacks Amber +2 -> ACTION_CARD_DELAY -> Seat 1 PRE_DRAW buffer
        check(eng.playCard(2, 0), "Seat 2 stacks Amber +2");
        check(eng.pendingDrawStack() == 4, "Pending stack should be 4");
        for (int t = 0; t < StarlampMatchEngine.ACTION_CARD_BUFFER_TICKS + 1; t++) eng.tick();
        check(eng.activeSeat() == 1, "CCW next after 2 is 1");
        check(eng.bufferKind() == BufferKind.PRE_DRAW, "Seat 1 enters PRE_DRAW buffer");

        // Seat 1 has WILD_COLOR + Frost 2 -> CANNOT block +2! Clicking confirm executes draw
        // immediately
        check(
                !eng.isCardPlayable(StarlampCard.wild(CardKind.WILD_COLOR)),
                "Wild cannot block +2 stack");
        int before = eng.seat(1).hand.size();
        check(eng.confirmPendingBuffer(1), "Seat 1 can click confirm to draw immediately");
        check(eng.seat(1).hand.size() == before + 4, "Seat 1 must auto-draw 4 cards");
        check(eng.pendingDrawStack() == 0, "Pending stack clears after draw");
        check(eng.activeSeat() == 1, "Remains briefly on Seat 1 during POST_DRAW_HOLD");
        check(eng.bufferKind() == BufferKind.POST_DRAW_HOLD, "Enters POST_DRAW_HOLD after draw");
        for (int t = 0; t < StarlampMatchEngine.POST_DRAW_HOLD_TICKS + 1; t++) eng.tick();
        check(eng.activeSeat() == 0, "Seat 1 advances to Seat 0 after POST_DRAW_HOLD");
    }

    private static void testAutoDrawAndSkipWhenStuck() {
        StarlampMatchEngine eng = new StarlampMatchEngine(new Random(9));
        eng.joinHuman(UUID.randomUUID(), "A", 0);
        eng.joinHuman(UUID.randomUUID(), "B", 1);
        eng.startMatch(0);
        eng.debugSetupTurn(
                0,
                StarlampCard.number(CardColor.CRIMSON, 9),
                CardColor.CRIMSON,
                List.of(
                        StarlampCard.number(CardColor.CRIMSON, 4),
                        StarlampCard.number(CardColor.CRIMSON, 2)),
                List.of(
                        StarlampCard.number(CardColor.PINE, 1),
                        StarlampCard.number(CardColor.FROST, 3)));

        // Seat 0 plays Crimson 4 -> Seat 1 has no Crimson, no 4, no Wild -> auto-draw 1 & skip back
        // to 0
        check(eng.playCard(0, 0), "Seat 0 plays Crimson 4");
        check(eng.activeSeat() == 1, "Turn moves to Seat 1");
        for (int t = 0; t < StarlampMatchEngine.AUTO_DRAW_TICKS + 2; t++) eng.tick();
        check(eng.seat(1).hand.size() == 3, "Seat 1 drew exactly 1 card");
        check(eng.bufferKind() == BufferKind.POST_DRAW_HOLD, "Holds briefly on drawer after draw");
        drainBuffersToPlayable(eng);
        check(eng.activeSeat() == 0, "Seat 1 skipped back to Seat 0 after POST_DRAW_HOLD");
    }

    private static void testWildColorTintAndSelection() {
        StarlampMatchEngine eng = new StarlampMatchEngine(new Random(11));
        eng.joinHuman(UUID.randomUUID(), "A", 0);
        eng.joinHuman(UUID.randomUUID(), "B", 1);
        eng.startMatch(0);
        eng.debugSetupTurn(
                0,
                StarlampCard.number(CardColor.CRIMSON, 5),
                CardColor.CRIMSON,
                List.of(
                        StarlampCard.wild(CardKind.WILD_COLOR),
                        StarlampCard.number(CardColor.PINE, 1)),
                List.of(
                        StarlampCard.number(CardColor.PINE, 7),
                        StarlampCard.number(CardColor.AMBER, 2)));

        check(eng.playCard(0, 0), "Seat 0 plays WILD_COLOR");
        check(eng.phase() == MatchPhase.CHOOSING_COLOR, "Enters CHOOSING_COLOR");
        check(eng.pickWildColor(0, CardColor.PINE), "Picks PINE");
        check(eng.activeColor() == CardColor.PINE, "Active color locked to PINE");
        check(eng.topWildDisplayColor() == CardColor.PINE, "Table card display tint set to PINE");
        check(eng.activeSeat() == 1, "Advances to Seat 1");
    }

    private static void testWheelAlwaysSkips() {
        boolean sawZero = false;
        boolean sawPenalty = false;
        for (int seed = 1; seed <= 40 && !(sawZero && sawPenalty); seed++) {
            StarlampMatchEngine eng = new StarlampMatchEngine(new Random(seed));
            eng.joinHuman(UUID.randomUUID(), "A", 0);
            eng.joinHuman(UUID.randomUUID(), "B", 1);
            eng.startMatch(0);
            eng.debugSetupTurn(
                    0,
                    StarlampCard.number(CardColor.CRIMSON, 3),
                    CardColor.CRIMSON,
                    List.of(
                            StarlampCard.wild(CardKind.WILD_WHEEL),
                            StarlampCard.number(CardColor.AMBER, 8)),
                    List.of(
                            StarlampCard.number(CardColor.PINE, 2),
                            StarlampCard.number(CardColor.FROST, 9)));

            check(eng.playCard(0, 0), "Plays WILD_WHEEL");
            check(eng.phase() == MatchPhase.ACTION_BUFFER, "Enters PRE_WHEEL buffer first");
            check(eng.bufferKind() == BufferKind.PRE_WHEEL, "BufferKind is PRE_WHEEL");
            check(eng.activeColor() == null, "Color must be FREE after WILD_WHEEL");
            // Victim clicks floating button to spin immediately!
            check(eng.confirmPendingBuffer(1), "Victim triggers wheel immediately");
            check(eng.phase() == MatchPhase.WHEEL_SPIN, "Enters WHEEL_SPIN");
            int penalty = StarlampMatchEngine.WHEEL_SECTORS[eng.wheelTargetSector()];
            int before = eng.seat(1).hand.size();
            for (int t = 0; t < StarlampMatchEngine.WHEEL_SPIN_TICKS + 2; t++) eng.tick();

            if (penalty == 0) {
                sawZero = true;
                check(eng.seat(1).hand.size() == before, "+0 draws no cards");
                check(eng.bufferKind() == BufferKind.SKIPPED_HOLD, "+0 skips without drawing");
                check(!eng.playCard(1, 0), "No free play on +0");
                drainBuffersToPlayable(eng);
                check(
                        eng.activeSeat() == 0 && eng.phase() == MatchPhase.PLAYING_TURN,
                        "Caster resumes");
                check(eng.activeColor() == null, "Caster can play any color");
            } else {
                sawPenalty = true;
                check(eng.seat(1).hand.size() == before + penalty, "Victim draws wheel penalty");
                check(
                        eng.bufferKind() == BufferKind.POST_DRAW_HOLD,
                        "Holds briefly on victim after wheel draw");
                drainBuffersToPlayable(eng);
                check(eng.activeSeat() == 0, "Victim is skipped after POST_DRAW_HOLD");
                check(eng.activeColor() == null, "Next player still gets free color");
            }
        }
        check(sawZero && sawPenalty, "Should cover both +0 and >0 wheel outcomes");
    }

    private static void testWildStarTideImmunityAndPersistence() {
        boolean sawSafe = false;
        boolean sawHit = false;
        for (int seed = 1; seed <= 40 && !(sawSafe && sawHit); seed++) {
            StarlampMatchEngine eng = new StarlampMatchEngine(new Random(seed));
            eng.joinHuman(UUID.randomUUID(), "A", 0);
            eng.joinHuman(UUID.randomUUID(), "B", 1);
            eng.startMatch(0);
            eng.debugSetupTurn(
                    0,
                    StarlampCard.number(CardColor.FROST, 3),
                    CardColor.FROST,
                    List.of(
                            StarlampCard.wild(CardKind.WILD_STARTIDE),
                            StarlampCard.number(CardColor.PINE, 5)),
                    List.of(
                            StarlampCard.number(CardColor.PINE, 2),
                            StarlampCard.number(CardColor.CRIMSON, 4)));

            check(eng.playCard(0, 0), "Plays WILD_STARTIDE");
            check(eng.starTideActive(), "Star Tide becomes active");
            check(eng.starTideCasterSeat() == 0, "Caster seat recorded as immune");
            check(eng.phase() == MatchPhase.ACTION_BUFFER, "Enters PRE_STARTIDE buffer first");
            check(eng.bufferKind() == BufferKind.PRE_STARTIDE, "BufferKind is PRE_STARTIDE");
            check(eng.activeColor() == null, "Color is FREE after WILD_STARTIDE");
            check(eng.confirmPendingBuffer(1), "Target triggers Star Tide immediately");
            check(
                    eng.phase() == MatchPhase.STARTIDE_SPIN,
                    "Non-caster enters STARTIDE_SPIN after buffer");

            boolean danger = eng.starTideOutcomeDanger();
            int before = eng.seat(1).hand.size();
            for (int t = 0; t < StarlampMatchEngine.STARTIDE_SPIN_TICKS + 2; t++) eng.tick();
            if (danger) {
                sawHit = true;
                check(!eng.starTideActive(), "Star Tide ends after hitting someone");
                check(eng.seat(1).hand.size() == before + 4, "Hit target draws 4 cards");
                check(eng.bufferKind() == BufferKind.POST_DRAW_HOLD, "Holds briefly on hit target");
                drainBuffersToPlayable(eng);
                check(eng.activeSeat() == 0, "Hit target is skipped after POST_DRAW_HOLD");
            } else {
                sawSafe = true;
                check(eng.starTideActive(), "Star Tide persists after Safe roll");
                check(eng.seat(1).hand.size() == before, "Safe target draws 0");
                check(eng.activeSeat() == 1, "Safe target takes turn normally");
                drainBuffersToPlayable(eng);
                // Safe target plays Pine 2 -> returns to Seat 0 (the caster) -> caster must NOT
                // spin!
                check(eng.playCard(1, 0), "Safe target plays any color card");
                check(eng.activeSeat() == 0, "Returns to caster");
                check(
                        eng.bufferKind() == BufferKind.TURN_PRE_DELAY,
                        "Caster is immune to own Star Tide (gets normal turn pre-delay)!");
                drainBuffersToPlayable(eng);
                check(
                        eng.phase() == MatchPhase.PLAYING_TURN,
                        "Caster enters PLAYING_TURN directly!");
            }
        }
        check(sawSafe && sawHit, "Should cover both Safe and Danger Star Tide outcomes");
    }

    private static void testReverseInTwoPlayersAdvancesToOpponent() {
        StarlampMatchEngine eng = new StarlampMatchEngine(new Random(21));
        eng.joinHuman(UUID.randomUUID(), "A", 0);
        eng.joinHuman(UUID.randomUUID(), "B", 1);
        eng.startMatch(0);
        eng.debugSetupTurn(
                0,
                StarlampCard.number(CardColor.PINE, 6),
                CardColor.PINE,
                List.of(
                        StarlampCard.action(CardColor.PINE, CardKind.REVERSE),
                        StarlampCard.number(CardColor.PINE, 1)),
                List.of(StarlampCard.number(CardColor.PINE, 9)));

        check(eng.playCard(0, 0), "Seat 0 plays Reverse in 2P");
        check(!eng.counterClockwise(), "Direction flipped to CW");
        check(eng.bufferKind() == BufferKind.ACTION_CARD_DELAY, "Reverse enters ACTION_CARD_DELAY");
        drainBuffersToPlayable(eng);
        check(
                eng.activeSeat() == 1,
                "In 2-player mode, Reverse advances turn to opponent (Seat 1)");
        check(
                eng.lastToastKind() == StarlampMatchEngine.TOAST_REVERSE,
                "Playing Reverse emits TOAST_REVERSE feedback");
    }

    private static void testTenFullRandomMatchesNeverDeadlock() {
        for (int match = 0; match < 10; match++) {
            StarlampMatchEngine eng = new StarlampMatchEngine(new Random(1000L + match));
            UUID host = UUID.randomUUID();
            eng.joinHuman(host, "Host", 0);
            eng.addAiAtSeat(0, 1);
            eng.addAiAtSeat(0, 2);
            eng.addAiAtSeat(0, 3);
            check(eng.startMatch(0), "Full 4-player match starts");
            // Convert host to AI by standing up? No, if 0 humans remain it resets; instead drive
            // host with AI helper
            int ticks = 0;
            while (eng.phase() != MatchPhase.FINISHED && ticks < 25000) {
                if (eng.activeSeat() == 0) {
                    if (eng.phase() == MatchPhase.CHOOSING_COLOR) {
                        eng.pickWildColor(
                                0,
                                StarlampAiPlayer.chooseWildColor(
                                        eng.seat(0).hand, new Random(ticks)));
                    } else if (eng.phase() == MatchPhase.PLAYING_TURN) {
                        boolean[] mask = eng.playableMaskFor(0);
                        int next = eng.nextOccupiedSeat(0, 1);
                        int pick =
                                StarlampAiPlayer.chooseCardIndex(
                                        eng.seat(0).hand,
                                        mask,
                                        eng.activeColor(),
                                        eng.pendingDrawStack(),
                                        eng.seat(next).hand.size(),
                                        eng.starTideActive(),
                                        new Random(ticks));
                        if (pick >= 0) eng.playCard(0, pick);
                    }
                }
                eng.tick();
                ticks++;
            }
            check(
                    eng.phase() == MatchPhase.FINISHED,
                    "Match " + match + " must finish within 25k ticks");
            check(
                    eng.winnerSeat() >= 0 && eng.seat(eng.winnerSeat()).hand.isEmpty(),
                    "Winner has 0 cards");
            check(eng.winningCard() != null, "Winning card recorded");
            check(eng.buildRankings().size() == 4, "All 4 rankings generated");
        }
    }
}

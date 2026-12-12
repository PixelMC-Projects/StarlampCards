/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.game;

import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;
import cn.pixelmc.starlampcards.game.StarlampCard.CardKind;

import java.util.List;
import java.util.Random;

/**
 * Medium-difficulty fair AI for Starlamp Cards (星灯纸牌). Sees ONLY its own hand and public table
 * state (never peeks at human hands): - Stacks +2 when threatened - Uses SKIP / DRAW_TWO /
 * WILD_WHEEL / WILD_STARTIDE smartly when next player is low on cards - Prefers playing colored
 * cards matching its majority suit, saving wilds as safety valves - Emits occasional light
 * Winter-Station speech bubbles
 */
public final class StarlampAiPlayer {
    public static final String[] AI_NAMES = {"雪鸮", "灰狐", "松鼠", "银鹿"};
    private static final String[] BUBBLE_STACK = {"叠起来！", "别客气，继续叠！", "接好这手 +2"};
    private static final String[] BUBBLE_WILD = {"换个运气试试", "交给星灯转盘！", "星潮来咯，祝好运"};
    private static final String[] BUBBLE_LOW = {"只剩一张啦", "快要收尾了！"};
    private static final String[] BUBBLE_DRAW = {"手下留情呀", "哎呀，没接上…"};

    private StarlampAiPlayer() {}

    /** Chooses a legal hand index to play; assumes at least one card in hand is legal. */
    public static int chooseCardIndex(
            List<StarlampCard> hand,
            boolean[] playable,
            CardColor activeColor,
            int pendingDrawStack,
            int nextPlayerCardCount,
            boolean starTideActive,
            Random rng) {
        int[] suitCounts = new int[4];
        for (StarlampCard c : hand) {
            if (!c.isWild()) {
                suitCounts[c.color().ordinal()]++;
            }
        }

        int bestIdx = -1;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < hand.size(); i++) {
            if (!playable[i]) continue;
            StarlampCard card = hand.get(i);
            double score =
                    scoreCard(
                            card,
                            suitCounts,
                            activeColor,
                            pendingDrawStack,
                            nextPlayerCardCount,
                            starTideActive,
                            hand.size());
            // Tiny random jitter for natural non-robotic play
            score += rng.nextDouble() * 4.5;
            if (score > bestScore) {
                bestScore = score;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private static double scoreCard(
            StarlampCard card,
            int[] suitCounts,
            CardColor activeColor,
            int pendingDrawStack,
            int nextPlayerCards,
            boolean starTideActive,
            int ownHandSize) {
        if (pendingDrawStack > 0) {
            // Must stack +2; prefer the suit we hold fewer of or match activeColor
            return 100.0 + (card.color() == activeColor ? 8.0 : 0.0);
        }

        boolean nextDangerous = nextPlayerCards <= 2;
        if (card.isWild()) {
            // Save wilds until needed, unless next player is about to win or hand is tiny
            double base = ownHandSize <= 2 ? 78.0 : 32.0;
            if (card.kind() == CardKind.WILD_WHEEL) {
                base += nextDangerous ? 46.0 : 8.0;
            } else if (card.kind() == CardKind.WILD_STARTIDE) {
                if (starTideActive) {
                    base -= 18.0;
                } else {
                    base += nextDangerous ? 42.0 : 12.0;
                }
            } else if (card.kind() == CardKind.WILD_COLOR) {
                base += 4.0;
            }
            return base;
        }

        double score = 50.0;
        int sameSuit = suitCounts[card.color().ordinal()];
        // Slightly prefer playing suits we have many cards of, or switching into our strongest suit
        score += sameSuit * 3.5;
        if (activeColor != null && card.color() != activeColor) {
            // Switching color via matching value/action into our abundant suit is smart
            score += sameSuit * 2.5;
        }

        switch (card.kind()) {
            case DRAW_TWO -> score += nextDangerous ? 36.0 : 14.0;
            case SKIP -> score += nextDangerous ? 28.0 : 10.0;
            case REVERSE -> score += nextDangerous ? 20.0 : 8.0;
            case NUMBER -> score += card.number() * 0.6;
            default -> {}
        }
        return score;
    }

    /** Picks the suit the AI holds the most of (fallback random). */
    public static CardColor chooseWildColor(List<StarlampCard> hand, Random rng) {
        int[] counts = new int[4];
        for (StarlampCard c : hand) {
            if (!c.isWild()) {
                counts[c.color().ordinal()]++;
            }
        }
        int best = rng.nextInt(4);
        int max = -1;
        for (int i = 0; i < 4; i++) {
            if (counts[i] > max) {
                max = counts[i];
                best = i;
            }
        }
        return CardColor.SUITS[best];
    }

    public static String maybeBubbleOnPlay(StarlampCard played, int remainingCards, Random rng) {
        if (remainingCards == 1 && rng.nextFloat() < 0.72f) {
            return BUBBLE_LOW[rng.nextInt(BUBBLE_LOW.length)];
        }
        if (played.kind() == CardKind.DRAW_TWO && rng.nextFloat() < 0.48f) {
            return BUBBLE_STACK[rng.nextInt(BUBBLE_STACK.length)];
        }
        if (played.isWild() && rng.nextFloat() < 0.45f) {
            return BUBBLE_WILD[rng.nextInt(BUBBLE_WILD.length)];
        }
        return null;
    }

    public static String maybeBubbleOnDraw(int drawnCount, Random rng) {
        if (drawnCount >= 2 && rng.nextFloat() < 0.55f) {
            return BUBBLE_DRAW[rng.nextInt(BUBBLE_DRAW.length)];
        }
        return null;
    }
}

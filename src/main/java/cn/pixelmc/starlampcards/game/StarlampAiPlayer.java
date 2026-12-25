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

    /** Only describe public events. Each line stays within the quick-bubble text budget. */
    enum Remark {
        FOLLOW(28, "我也跟一张。", "这张正好！", "接得上。", "轮到我啦。", "就它了。"),
        ONE_LEFT(95, "只剩一张啦！", "手里还一张。", "就差最后一张！"),
        SKIP(75, "这轮先歇歇。", "下家停一停！", "跳过一位！"),
        REVERSE(75, "掉头啦！", "转个方向！", "这回反着走。"),
        PLUS_TWO(85, "接好这张 +2！", "来张 +2！", "这张加二，谁接？"),
        STACK(90, "再叠两张！", "这手 +2 我接了！", "再加二，接得住吗？"),
        COLOR(80, "让我挑个花色。", "花色由我选啦！", "瞧瞧选哪种花色。"),
        WHEEL(85, "交给星灯转盘！", "转盘上场！", "转盘会停在哪儿？"),
        TIDE(85, "星潮来了，祝好运！", "小心星潮！", "听，星潮来了。"),
        DRAW_ONE(45, "摸一张，过。", "这手接不上。", "我先摸一张。"),
        PAY_STACK(85, "叠不动了，我补。", "这摞我收下了。", "没接住，补牌。"),
        WHEEL_ZERO(90, "零张！这轮我过。", "不用补，歇一轮。", "转了个零，过。"),
        WHEEL_DRAW(80, "转盘让我补牌啦。", "转盘没放过我。", "转盘这手我收了。"),
        TIDE_HIT(100, "呜哇，被星潮砸中了！", "星潮送了我四张。", "星潮砸中我啦！"),
        TIDE_SAFE(65, "躲过星潮了！", "好险，星潮擦肩。", "星潮没砸中我！");

        private final int percent;
        private final String[] lines;

        Remark(int percent, String... lines) {
            this.percent = percent;
            this.lines = lines;
        }

        String pick(Random rng, String previous) {
            if (rng.nextInt(100) >= percent) return null;
            int i = rng.nextInt(lines.length);
            if (lines[i].equals(previous)) {
                i = (i + 1 + rng.nextInt(lines.length - 1)) % lines.length;
            }
            return lines[i];
        }
    }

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

    /** Compatibility entry point for callers without public table state. */
    public static CardColor chooseWildColor(List<StarlampCard> hand, Random ignored) {
        return chooseWildColor(hand, null, 0);
    }

    /** Prefer depth, then the strongest follow-up. On exact ties, change the previous suit. */
    static CardColor chooseWildColor(List<StarlampCard> hand, CardColor previous, int round) {
        CardColor[] suits = CardColor.SUITS;
        int[] counts = new int[suits.length];
        int[] strongest = new int[suits.length];
        for (StarlampCard card : hand) {
            if (card.isWild()) continue;
            int suit = card.color().ordinal();
            counts[suit]++;
            int strength =
                    switch (card.kind()) {
                        case DRAW_TWO -> 12;
                        case SKIP -> 11;
                        case REVERSE -> 10;
                        default -> card.number();
                    };
            strongest[suit] = Math.max(strongest[suit], strength);
        }
        // No locked suit after a wheel or tide. Rotate ties by round instead of favoring red.
        int start = previous != null && previous.isSuit() ? previous.ordinal() + 1 : round;
        start = Math.floorMod(start, suits.length);
        int best = start;
        for (int offset = 1; offset < suits.length; offset++) {
            int i = (start + offset) % suits.length;
            if (counts[i] > counts[best]
                    || (counts[i] == counts[best] && strongest[i] > strongest[best])) {
                best = i;
            }
        }
        return suits[best];
    }

    static Remark playRemark(StarlampCard played, int remainingCards, int pendingDrawStack) {
        if (remainingCards == 1) return Remark.ONE_LEFT;
        return switch (played.kind()) {
            case NUMBER -> Remark.FOLLOW;
            case SKIP -> Remark.SKIP;
            case REVERSE -> Remark.REVERSE;
            case DRAW_TWO -> pendingDrawStack > 0 ? Remark.STACK : Remark.PLUS_TWO;
            case WILD_COLOR -> Remark.COLOR;
            case WILD_WHEEL -> Remark.WHEEL;
            case WILD_STARTIDE -> Remark.TIDE;
        };
    }

    public static String maybeBubbleOnPlay(StarlampCard played, int remainingCards, Random rng) {
        if (remainingCards <= 0) return null;
        return playRemark(played, remainingCards, 0).pick(rng, "");
    }

    public static String maybeBubbleOnDraw(int drawnCount, Random rng) {
        if (drawnCount <= 0) return null;
        return (drawnCount == 1 ? Remark.DRAW_ONE : Remark.PAY_STACK).pick(rng, "");
    }
}

/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.game;

import java.util.Comparator;
import java.util.Objects;

/** Immutable card representation for Starlamp Cards (星灯纸牌). */
public record StarlampCard(CardColor color, CardKind kind, int number)
        implements Comparable<StarlampCard> {

    /**
     * Canonical hand sort order:
     *
     * <ul>
     *   <li>Suit order: CRIMSON (红) -> FROST (蓝) -> AMBER (黄) -> PINE (绿) -> WILD (黑).
     *   <li>Within each colored suit: NUMBER 0..9 always left of action cards, followed by SKIP ->
     *       REVERSE -> DRAW_TWO.
     *   <li>Within WILD: WILD_COLOR (换色) -> WILD_WHEEL (转盘) -> WILD_STARTIDE (流星/星潮).
     * </ul>
     */
    public static final Comparator<StarlampCard> HAND_ORDER = StarlampCard::compareTo;

    public enum CardColor {
        CRIMSON("朱梅红", 0xFFC94F49, 0xFF9C302D, 0xFFE98A82),
        FROST("霜青蓝", 0xFF3E7EC2, 0xFF285890, 0xFF8EC2F2),
        AMBER("暖珀黄", 0xFFD99A2E, 0xFFA66F18, 0xFFF7D17A),
        PINE("雪松绿", 0xFF3E8C68, 0xFF286347, 0xFF89CFAF),
        WILD("星夜万能", 0xFF253054, 0xFF161D36, 0xFF7BE8DF);

        public static final CardColor[] SUITS = {CRIMSON, FROST, AMBER, PINE};

        public final String zhName;
        public final int primary;
        public final int deep;
        public final int light;

        CardColor(String zhName, int primary, int deep, int light) {
            this.zhName = zhName;
            this.primary = primary;
            this.deep = deep;
            this.light = light;
        }

        public boolean isSuit() {
            return this != WILD;
        }
    }

    public enum CardKind {
        NUMBER("数字牌", ""),
        SKIP("跳过牌", "下家本回合轮空"),
        REVERSE("反转牌", "反转出牌顺序"),
        DRAW_TWO("哆加牌", "下家只能叠 +2，否则补牌并跳过"),
        WILD_COLOR("焕色牌", "指定下一种颜色"),
        WILD_WHEEL("转盘牌", "下家 +0/+2/+4/+8，均跳过，不锁色"),
        WILD_STARTIDE("星潮牌", "他人出牌前 50% 判定 +4，不锁色");

        public final String zhName;
        public final String shortRule;

        CardKind(String zhName, String shortRule) {
            this.zhName = zhName;
            this.shortRule = shortRule;
        }

        public boolean isWild() {
            return this == WILD_COLOR || this == WILD_WHEEL || this == WILD_STARTIDE;
        }
    }

    public static StarlampCard number(CardColor suit, int digit) {
        if (!suit.isSuit() || digit < 0 || digit > 9) {
            throw new IllegalArgumentException("Invalid number card: " + suit + " " + digit);
        }
        return new StarlampCard(suit, CardKind.NUMBER, digit);
    }

    public static StarlampCard action(CardColor suit, CardKind kind) {
        if (!suit.isSuit() || kind == CardKind.NUMBER || kind.isWild()) {
            throw new IllegalArgumentException("Invalid action card: " + suit + " " + kind);
        }
        return new StarlampCard(suit, kind, -1);
    }

    public static StarlampCard wild(CardKind kind) {
        if (!kind.isWild()) {
            throw new IllegalArgumentException("Invalid wild card: " + kind);
        }
        return new StarlampCard(CardColor.WILD, kind, -1);
    }

    public boolean isWild() {
        return color == CardColor.WILD || kind.isWild();
    }

    public String displayName() {
        if (kind == CardKind.NUMBER) {
            return color.zhName + " " + number;
        }
        if (kind.isWild()) {
            return kind.zhName;
        }
        return color.zhName + " · " + kind.zhName;
    }

    public String cornerLabel() {
        return switch (kind) {
            case NUMBER -> Integer.toString(number);
            case SKIP -> "⊘";
            case REVERSE -> "⇄";
            case DRAW_TWO -> "+2";
            case WILD_COLOR -> "✦";
            case WILD_WHEEL -> "◎";
            case WILD_STARTIDE -> "✧";
        };
    }

    @Override
    public int compareTo(StarlampCard other) {
        Objects.requireNonNull(other, "other");
        int cmp = Integer.compare(colorOrder(this.color), colorOrder(other.color));
        if (cmp != 0) return cmp;
        cmp = Integer.compare(kindOrder(this.kind), kindOrder(other.kind));
        if (cmp != 0) return cmp;
        return Integer.compare(this.number, other.number);
    }

    private static int colorOrder(CardColor color) {
        return switch (color) {
            case CRIMSON -> 0;
            case FROST -> 1;
            case AMBER -> 2;
            case PINE -> 3;
            case WILD -> 4;
        };
    }

    private static int kindOrder(CardKind kind) {
        return switch (kind) {
            case NUMBER -> 0;
            case SKIP -> 1;
            case REVERSE -> 2;
            case DRAW_TWO -> 3;
            case WILD_COLOR -> 4;
            case WILD_WHEEL -> 5;
            case WILD_STARTIDE -> 6;
        };
    }
}

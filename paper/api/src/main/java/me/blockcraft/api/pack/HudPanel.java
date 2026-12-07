package me.blockcraft.api.pack;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;

import java.util.List;
import java.util.Map;

/**
 * Glyphs the pack's text shader moves into a corner of the screen. Each glyph's colour names the corner, its row below
 * the panel's top and its tint, so the glyphs' own heights never move them; {@code hud_panel.glsl} lists those colours.
 */
public final class HudPanel {

    /** Where the shader puts a panel, and the line that carries it there. */
    public enum Corner {
        /** On a boss bar line of its own. */
        TOP_LEFT(231),
        /** On the action bar, starting in the line's middle, with its top {@link #BOTTOM_RIGHT_HEIGHT} above the corner. */
        BOTTOM_RIGHT(232),
        /** On a boss bar line like the top-left, from the corner leftwards. */
        TOP_RIGHT(233),
        /**
         * On the action bar, starting in the line's middle, with each row counted from the top of a space
         * {@link #BOTTOM_CENTRE_AREA} tall that ends {@link #BOTTOM_CENTRE_BOTTOM} above the screen's bottom, just over the
         * hearts. A panel shorter than the space starts its rows lower, so it stands on that bottom.
         */
        BOTTOM_CENTRE(234),
        /**
         * Like {@link #BOTTOM_RIGHT}, drawn twice as large about the corner wherever the GUI leaves room for a panel
         * {@link #DOUBLED_WIDTH} wide at that size beside the hotbar and that size takes at most 15% of the GUI's width,
         * which needs a GUI 854 wide.
         */
        BOTTOM_RIGHT_DOUBLED(235);

        final int red;

        Corner(int red) {
            this.red = red;
        }
    }

    /** The shader's colours for a glyph, in the order of its tint table. */
    public enum Tint {
        WHITE, DIMMED, AQUA, RED, GOLD, SHADOW, YELLOW,
        /**
         * White like {@link #WHITE}, for Sternenfront's ability names, which the shader leaves out of a bottom-right panel
         * on a GUI too narrow for them, together with that panel's shadows.
         */
        LABEL;

        private static final Map<NamedTextColor, Tint> NAMED = Map.of(NamedTextColor.WHITE, WHITE, NamedTextColor.AQUA, AQUA,
                NamedTextColor.RED, RED, NamedTextColor.GOLD, GOLD, NamedTextColor.YELLOW, YELLOW);

        /** The tint that draws {@code colour}, one of the named colours the shader's table holds. */
        public static Tint of(NamedTextColor colour) {
            var tint = NAMED.get(colour);
            if (tint == null) {
                throw new IllegalArgumentException("The HUD panel shader has no tint for " + colour);
            }
            return tint;
        }
    }

    /** {@code text} drawn from {@code x} pixels after the panel's origin and {@code y} below its top. */
    public record Glyph(String text, int x, int y, Tint tint, boolean shadow, int advance) { }

    /**
     * How far above the bottom-right corner's margin the shader puts that panel's top: the height of Sternenfront's
     * column of ability tiles. A shorter panel starts its glyphs that much lower, so it stands on the same margin.
     */
    public static final int BOTTOM_RIGHT_HEIGHT = 108;
    /** The widest a {@link Corner#BOTTOM_RIGHT_DOUBLED} panel may be at its own size. */
    public static final int DOUBLED_WIDTH = 64;
    public static final int BOTTOM_CENTRE_AREA = 128;
    public static final int BOTTOM_CENTRE_BOTTOM = 42;
    static final int FIRST_TINT = 176;
    /** The menu tiles' capitals, which the panels' fonts share, with an underscore of the panels' own. */
    private static final String CAPITALS = UiFont.LABEL_LETTERS + "_";
    /** The capitals the panels' fonts draw two pixels wider, so their diagonals show; a three-pixel M reads as an N. */
    private static final String WIDE_LETTERS = "MNW";
    private static final int WIDE_ADVANCE = UiFont.LABEL_ADVANCE + 2;

    private HudPanel() {
    }

    /**
     * The glyphs as one line that ends where it began, so the client starts it where the panel's origin is meant to
     * be whatever it shows, and lines of other fonts or panels can follow it on the same action bar. Each glyph's colour
     * carries its row and tint; its shadow, when it has one, carries the same row.
     */
    public static Component render(Corner corner, Key font, List<Glyph> glyphs) {
        var line = Component.text();
        int cursor = 0;
        for (var glyph : glyphs) {
            if (glyph.x() != cursor) {
                line.append(UiFont.space(glyph.x() - cursor));
            }
            line.append(Component.text(glyph.text(), colour(corner, glyph.y(), glyph.tint())).font(font).shadowColor(glyph.shadow()
                    ? ShadowColor.shadowColor(0xFF000000 | colour(corner, glyph.y(), Tint.SHADOW).value()) : ShadowColor.none()));
            cursor = glyph.x() + glyph.advance();
        }
        if (cursor != 0) {
            line.append(UiFont.space(-cursor));
        }
        return line.build();
    }

    /** {@code text} in the capitals, with a question mark for any letter they lack. */
    public static String capitals(String text) {
        return UiFont.capitals(text, CAPITALS);
    }

    /** How wide the panels' fonts draw {@code capitals}. */
    public static int width(String capitals) {
        return capitals.codePoints().map(letter -> WIDE_LETTERS.indexOf(letter) >= 0 ? WIDE_ADVANCE : UiFont.LABEL_ADVANCE).sum();
    }

    /** {@code capitals} cut short with an ellipsis where they would draw wider than {@code width}. */
    public static String fitted(String capitals, int width) {
        if (width(capitals) <= width) {
            return capitals;
        }
        int end = capitals.length() - 1;
        while (end > 0 && width(capitals.substring(0, end) + "…") > width) {
            end--;
        }
        return capitals.substring(0, end) + "…";
    }

    /** {@code capitals} as a line of text on a panel, shadowed so it reads over a bright floor. */
    public static Glyph label(String capitals, int x, int y, Tint tint) {
        return new Glyph(capitals, x, y, tint, true, width(capitals));
    }

    private static TextColor colour(Corner corner, int row, Tint tint) {
        return TextColor.color(corner.red, row, FIRST_TINT + tint.ordinal());
    }
}

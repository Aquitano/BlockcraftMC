package me.blockcraft.api.pack;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentIteratorType;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

/**
 * The resource pack's inventory and HUD glyphs. Inventory titles draw a header, chest rows, and player inventory
 * at their native heights before drawing menu controls and text over them.
 */
public final class UiFont {

    public static final Key KEY = Key.key("blockcraft", "ui");
    /**
     * The vanilla letters from the pack's own copy, with the vanilla font behind them for anything else. Text whose width
     * the server counts draws in it, because a player's own pack may give {@code minecraft:font/ascii.png} other widths.
     */
    public static final Key TEXT = Key.key("blockcraft", "text");
    /** The letters German needs that the vanilla sheet lacks, which the pack draws beside its copy; DeployScreen spells with them. */
    public static final String TEXT_ACCENTS = "äöüÄÖÜß·…";
    /** The menu tiles' capitals, in the order the pack's label sheet draws them; Sternenfront's HUD fonts share them. */
    public static final String LABEL_LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789ÄÖÜ-.:!?…/+&";
    /** A label letter's width with its spacing, the same in every font that draws them. */
    public static final int LABEL_ADVANCE = 4;

    /** An authored layout on Sternenfront's six-row panel. */
    public enum Overlay {
        STERNENFRONT_CLASS('\uE130'), STERNENFRONT_FACTIONS('\uE132'), STERNENFRONT_VOTE('\uE133');

        private final char glyph;

        Overlay(char glyph) {
            this.glyph = glyph;
        }

        char glyph() {
            return glyph;
        }
    }

    /** The chest screen is 176 pixels wide and its title starts 8 pixels in; a glyph is followed by one pixel of spacing. */
    private static final int PANEL_WIDTH = 176;
    private static final int TITLE_X = 8;
    private static final int GLYPH_SPACING = 1;
    private static final int UNKNOWN_ADVANCE = 6;
    /** Each letter's advance in {@link #TEXT}, which {@code resourcepack/PackArt.java} measures from the pack's sheets. */
    private static final Map<Integer, Integer> TEXT_ADVANCES = textAdvances();
    private static final int MAX_ROWS = 6;
    private static final Key MENU = Key.key("blockcraft", "menu/screen");
    private static final Key MENU_TITLE = Key.key("blockcraft", "menu/title");
    private static final Key PLAQUE_FONT = Key.key("blockcraft", "navigator/screen");
    // The backstep after each joined piece cancels the bitmap font's one-pixel spacing.
    private static final String PLAQUE_LEFT = "\uE007\uE006";
    private static final String PLAQUE_MIDDLE = "\uE008\uE006";
    private static final char PLAQUE_RIGHT = '\uE009';
    private static final int[] PLAQUE_WIDTHS = {72, 96, 120, 144, 168};
    private static final int PLAQUE_INSET = 9;
    private static final TextColor PLAQUE_INK = TextColor.color(0xffedc4);

    private static final char HEADER = '\uE000';
    private static final char BACK_ONE_STRIP = '\uE001';
    private static final char SLOT_ROW = '\uE008';
    private static final char CARD_ROW = '\uE010';
    private static final char INVENTORY = '\uE020';
    private static final char TOOLBAR = '\uE030';
    private static final char STERNENFRONT_PANEL = '\uE126';
    private static final char SHIFT_LEFT_BASE = '\uE800';
    private static final char SHIFT_RIGHT_BASE = '\uE810';
    private static final int SHIFT_BITS = 8;
    private static final Key TILES = Key.key("blockcraft", "tiles");
    /** A dark plate behind a line of text, one glyph for each power of two of its width up to 256 pixels. */
    private static final char BACKING_BASE = '\uE830';
    private static final int BACKING_BITS = 9;
    private static final int BACKING_MARGIN = 4;
    /** The frame around a chosen large tile, one glyph for each row a large tile can start in. */
    private static final char SELECTED_LARGE_BASE = '\uE380';
    /** The same frame around a wide tile, one glyph for each row. */
    private static final char SELECTED_WIDE_BASE = '\uE390';
    /** The panel's plain body, as large as one toolbar button. */
    private static final char NO_TOOLBAR_BUTTON = '\uE134';
    private static final int TOOLBAR_BUTTON_WIDTH = 52;

    private UiFont() {
    }

    /** The panel for a chest with {@code rows} rows, then {@code title} where the vanilla title would be. */
    public static Component menuTitle(int rows, boolean toolbar, boolean cards, Component title) {
        if (rows < 1 || rows > MAX_ROWS) throw new IllegalArgumentException("Invalid chest row count: " + rows);
        var strips = new StringBuilder().append(HEADER);
        for (int row = 0; row < rows; row++) {
            char strip = (char) ((cards ? CARD_ROW : SLOT_ROW) + row);
            if (row == 0 && (toolbar || cards)) strip = TOOLBAR;
            strips.append(BACK_ONE_STRIP).append(strip);
        }
        strips.append(BACK_ONE_STRIP).append((char) (INVENTORY + rows - 1));
        return at(0, Component.text(strips.toString()).font(MENU), PANEL_WIDTH + GLYPH_SPACING).append(title);
    }

    public static Component plaqueTitle(Component title) {
        for (var part : title.iterable(ComponentIteratorType.DEPTH_FIRST)) {
            if (!(part instanceof TextComponent) || (part.font() != null && !TEXT.equals(part.font()))) {
                return title;
            }
        }
        String label = titleLabel(title);
        if (label.isEmpty() || !label.codePoints().allMatch(c -> c == '–' || TEXT_ADVANCES.containsKey(c))) return title;
        int width = label.codePoints().map(UiFont::advance).sum();
        int limit = PLAQUE_WIDTHS[PLAQUE_WIDTHS.length - 1] - 2 * PLAQUE_INSET;
        if (width > limit) {
            int end = label.length();
            width += advance('…');
            while (width > limit) {
                int letter = label.codePointBefore(end);
                width -= advance(letter);
                end -= Character.charCount(letter);
            }
            label = label.substring(0, end) + "…";
        }

        int size = 0;
        while (PLAQUE_WIDTHS[size] < width + 2 * PLAQUE_INSET) size++;
        int plaqueWidth = PLAQUE_WIDTHS[size];
        String pieces = PLAQUE_LEFT + PLAQUE_MIDDLE.repeat(size + 2) + PLAQUE_RIGHT;
        return at((PANEL_WIDTH - plaqueWidth) / 2, Component.text(pieces).font(PLAQUE_FONT), plaqueWidth + GLYPH_SPACING)
                .append(space((PANEL_WIDTH - width) / 2 - TITLE_X))
                .append(Component.text(label, PLAQUE_INK).font(MENU_TITLE));
    }

    /** The six-row Sternenfront panel, its authored overlay and the supplied title. */
    public static Component overlaid(Overlay overlay, Component title) {
        return overlaid(KEY, STERNENFRONT_PANEL, overlaid(KEY, overlay.glyph(), title));
    }

    /** {@code glyph} of {@code font}, a picture as wide as the chest screen that a game draws instead of the panel, then {@code title}. */
    public static Component overlaid(Key font, char glyph, Component title) {
        return Component.text()
                .append(Component.text().color(NamedTextColor.WHITE)
                        .append(Component.text(shift(-TITLE_X)).font(KEY))
                        .append(Component.text(glyph).font(font))
                        .append(Component.text(shift(TITLE_X - PANEL_WIDTH - GLYPH_SPACING)).font(KEY)))
                .append(title)
                .build();
    }

    public static Component tile(MenuTile.Placement tile, Component label) {
        int x = 8 + tile.slot() % 9 * 18;
        boolean wide = tile.shape() == MenuTile.Shape.WIDE;
        int labelX = x + (wide ? 26 : 3);
        int maxLetters = wide ? 11 : 12;
        String text = capitals(PlainTextComponentSerializer.plainText().serialize(label), LABEL_LETTERS);
        if (text.length() > maxLetters) {
            text = text.substring(0, maxLetters - 1) + "…";
        }
        return Component.text()
                .append(at(x, Component.text(tile.glyph()).font(TILES), tile.shape().width() + 1))
                .append(at(labelX, Component.text(text).font(Key.key("blockcraft",
                        "label_" + tile.shape().name().toLowerCase(Locale.ROOT) + "_" + tile.slot() / 9)), text.length() * LABEL_ADVANCE))
                .build();
    }

    /** A white frame around {@code tile}, which marks it as the viewer's own choice among its neighbours. */
    public static Component selected(MenuTile.Placement tile) {
        char base = tile.shape() == MenuTile.Shape.LARGE ? SELECTED_LARGE_BASE : SELECTED_WIDE_BASE;
        return at(7 + tile.slot() % 9 * 18, Component.text((char) (base + tile.slot() / 9)).font(TILES), tile.shape().width() + 3);
    }

    /**
     * {@code capitals}, already in {@link #LABEL_LETTERS}, on the large {@code tile} between its picture and its label,
     * where a vote card leaves room for its count.
     */
    public static Component note(MenuTile.Placement tile, String capitals, TextColor color) {
        return at(8 + tile.slot() % 9 * 18 + 3, Component.text(capitals).color(color)
                .font(Key.key("blockcraft", "label_note_" + tile.slot() / 9)), capitals.length() * LABEL_ADVANCE);
    }

    /** Paints the panel's body over the toolbar button that starts in {@code column}, for a menu with nothing to put there. */
    public static Component noToolbarButton(int column) {
        return at(8 + column * 18, Component.text(NO_TOOLBAR_BUTTON).font(KEY), TOOLBAR_BUTTON_WIDTH + GLYPH_SPACING);
    }

    /** {@code capitals}, already in {@link #LABEL_LETTERS}, in the row of {@code slot}, starting {@code x} pixels into it. */
    public static Component rowLabel(int slot, int x, String capitals, TextColor color) {
        return at(8 + slot % 9 * 18 + x, Component.text(capitals).color(color)
                .font(Key.key("blockcraft", "label_wide_" + slot / 9)), capitals.length() * LABEL_ADVANCE);
    }

    public static String titleLabel(Component title) {
        var label = PlainTextComponentSerializer.plainText().serialize(title).strip();
        return label.startsWith("» ") ? label.substring(2).stripLeading() : label;
    }

    public static String fit(String text, int pixels) {
        int width = width(Component.text(text));
        if (width <= pixels) return text;
        int end = text.length();
        int ellipsis = advance('…');
        while (end > 0 && width + ellipsis > pixels) {
            int letter = text.codePointBefore(end);
            width -= advance(letter);
            end -= Character.charCount(letter);
        }
        return ellipsis <= pixels ? text.substring(0, end) + "…" : "";
    }

    /** {@code text} in capitals from {@code letters}: any space as a space, and a question mark for a letter they lack. */
    public static String capitals(String text, String letters) {
        var capitals = new StringBuilder();
        text.toUpperCase(Locale.ROOT).codePoints().forEach(codepoint -> {
            if (Character.isWhitespace(codepoint) || Character.isSpaceChar(codepoint)) {
                capitals.append(' ');
            } else {
                capitals.appendCodePoint(letters.indexOf(codepoint) >= 0 ? codepoint : '?');
            }
        });
        return capitals.toString();
    }

    private static Component at(int x, Component image, int width) {
        return Component.text().color(NamedTextColor.WHITE)
                .append(Component.text(shift(x - TITLE_X)).font(KEY))
                .append(image)
                .append(Component.text(shift(TITLE_X - x - width)).font(KEY)).build();
    }

    /** {@code text} then empty space up to {@code width}, so what follows stays put however long {@code text} is. */
    public static Component leftAligned(Component text, int width) {
        return Component.empty().append(measured(text)).append(gap(width - width(text)));
    }

    /** Empty space up to {@code width}, then {@code text}, so what is before it stays put however long {@code text} is. */
    public static Component rightAligned(Component text, int width) {
        return Component.empty().append(gap(width - width(text))).append(measured(text));
    }

    /** {@code text} in {@link #TEXT}, the font whose widths {@link #width} counts, unless a part of it names its own. */
    public static Component measured(Component text) {
        return Component.text().font(TEXT).append(text).build();
    }

    private static Component gap(int pixels) {
        return Component.text(shift(Math.max(0, pixels))).font(KEY);
    }

    /** How wide the client draws {@code text} in {@link #TEXT}; a letter the pack lacks counts as an average one. */
    public static int width(Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text).codePoints().map(UiFont::advance).sum();
    }

    private static int advance(int character) {
        return TEXT_ADVANCES.getOrDefault(character, UNKNOWN_ADVANCE);
    }

    private static Map<Integer, Integer> textAdvances() {
        var advances = new Properties();
        try (var input = UiFont.class.getResourceAsStream("/text-glyphs.properties")) {
            if (input == null) throw new IllegalStateException("Missing generated text glyph metrics");
            advances.load(new InputStreamReader(input, StandardCharsets.UTF_8));
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot load text glyph metrics", failure);
        }
        return advances.entrySet().stream().collect(Collectors.toUnmodifiableMap(
                entry -> Integer.parseInt((String) entry.getKey()), entry -> Integer.parseInt((String) entry.getValue())));
    }

    /** A 32-pixel picture centred on whatever text follows it, which it leaves where it was. */
    public static Component centredBehind(char glyph) {
        return Component.text(shift(-16) + glyph + shift(-17)).font(KEY);
    }

    /** As {@link #centredBehind(char)} for a 16-pixel picture, such as a half-size hit mark. */
    public static Component centredBehindHalf(char glyph) {
        return Component.text(shift(-8) + glyph + shift(-9)).font(KEY);
    }

    /** {@code marker}, which takes no room, moved to the middle of {@code line} and followed by it, as a centred line is drawn. */
    public static Component centredOn(Component line, Component marker) {
        return centredOn(measured(line), width(line), marker);
    }

    /** As {@link #centredOn(Component, Component)} for a {@code line} with glyphs of the pack, whose width the caller knows. */
    public static Component centredOn(Component line, int width, Component marker) {
        int half = width / 2;
        return Component.empty().append(gap(half)).append(marker).append(Component.text(shift(-half)).font(KEY)).append(line);
    }

    /**
     * {@code line}, which draws {@code width} pixels wide, on a dark plate with a margin around it: for a line over the
     * world, such as an action bar, where the scenery behind it may be any colour. The whole stays centred as the
     * line alone would be.
     */
    public static Component backed(Component line, int width) {
        int plate = Math.min(width + 2 * BACKING_MARGIN, (1 << BACKING_BITS) - 1);
        var glyphs = new StringBuilder();
        for (int bit = BACKING_BITS - 1; bit >= 0; bit--) {
            if ((plate >> bit & 1) != 0) {
                glyphs.append((char) (BACKING_BASE + bit)).append(shift(-1));
            }
        }
        return Component.empty().append(Component.text(glyphs + shift(BACKING_MARGIN - plate)).font(KEY).color(NamedTextColor.WHITE))
                .append(line).append(gap(BACKING_MARGIN));
    }

    /** {@code glyph} drawn over the {@code advance} pixels just written, which it must share to take no room. */
    public static Component over(char glyph, int advance) {
        return Component.text(shift(-advance) + glyph).font(KEY);
    }

    public static Component glyph(char glyph) {
        return Component.text(glyph).font(KEY);
    }

    /** Moves the cursor {@code pixels} to the right, or to the left when negative, without drawing anything. */
    public static Component space(int pixels) {
        return Component.text(shift(pixels)).font(KEY);
    }

    /** Moves the cursor by {@code pixels}, composed from the font's power-of-two spaces. */
    static String shift(int pixels) {
        char base = pixels < 0 ? SHIFT_LEFT_BASE : SHIFT_RIGHT_BASE;
        int remaining = Math.abs(pixels);
        var glyphs = new StringBuilder();
        int widest = 1 << (SHIFT_BITS - 1);
        while (remaining >= 2 * widest) {
            glyphs.append((char) (base + SHIFT_BITS - 1));
            remaining -= widest;
        }
        for (int bit = 0; bit < SHIFT_BITS; bit++) {
            if ((remaining & (1 << bit)) != 0) {
                glyphs.append((char) (base + bit));
            }
        }
        return glyphs.toString();
    }
}

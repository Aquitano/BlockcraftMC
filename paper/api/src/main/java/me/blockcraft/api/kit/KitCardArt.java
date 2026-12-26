package me.blockcraft.api.kit;

import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.message.Language;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;

final class KitCardArt {

    static final int PAGE_SIZE = 8;
    private static final Key SCREEN = font("screen");
    private static final TextColor CREAM = TextColor.color(0xfff1cb);
    private static final TextColor GOLD = TextColor.color(0xffd57b);
    private static final Map<String, Integer> GAMES = Map.of("skywars.kit.", 0, "qsg.kit.", 1, "endergames.kit.", 2);
    private static final Properties GLYPHS = loadGlyphs();

    private KitCardArt() {
    }

    private static Properties loadGlyphs() {
        var glyphs = new Properties();
        try (var stream = KitCardArt.class.getResourceAsStream("/kit-glyphs.properties")) {
            if (stream == null) throw new IllegalStateException("Missing kit glyphs");
            glyphs.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return glyphs;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static boolean supports(List<? extends UnlockableKit> kits) {
        return !kits.isEmpty() && GAMES.containsKey(kits.getFirst().itemPrefix())
                && kits.stream().allMatch(kit -> GLYPHS.containsKey(kit.item()));
    }

    static int rows(int visible) {
        return 2 * Math.ceilDiv(visible + 1, 3);
    }

    static int slot(int index) {
        return index / 3 * 18 + index % 3 * 3;
    }

    private static int language(Language language) {
        return language == Language.ENGLISH ? 1 : 0;
    }

    static Component browse(UnlockableKit kit, Language language, int rows, Component layers) {
        int panel = GAMES.get(kit.itemPrefix()) * 6 + language(language) * 3 + rows / 2 - 1;
        return UiFont.overlaid(SCREEN, glyph(panel), layers);
    }

    static Component card(UnlockableKit kit, Component name, Language language, int index, int price, boolean owned, boolean equipped) {
        int portrait = Integer.parseInt(GLYPHS.getProperty(kit.item()));
        int row = index / 3;
        int x = 7 + index % 3 * 54;
        int y = 17 + row * 36;
        int state = equipped ? 0 : owned ? 1 : 2;
        var layers = Component.text()
                .append(sprite(x, 512 + row * 8 + language(language) * 3 + state, 54))
                .append(sprite(x + 2, 256 + row * 32 + portrait, 50))
                .append(cardName(x, y + 19, plain(name).replaceFirst("[- ]Kit$", "")));
        if (state == 2) layers.append(small(x + 13, y + 27, Integer.toString(price), GOLD));
        return layers.build();
    }

    private static Component cardName(int x, int y, String name) {
        var text = Component.text(name, CREAM);
        int width = UiFont.width(text);
        if (width <= 51) return body(x + (55 - width) / 2, y, text);
        var glyphs = name.codePoints().toArray();
        int[] advances = new int[glyphs.length];
        width = 0;
        for (int i = 0; i < glyphs.length; i++) {
            advances[i] = glyphs[i] == ' ' ? 3 : Integer.parseInt(GLYPHS.getProperty(Integer.toString(glyphs[i])));
            width += advances[i];
        }
        // Tighten letter spacing before abbreviating a long operator-supplied name.
        int tighten = Math.min(Math.max(0, width - 51), glyphs.length - 1);
        int end = glyphs.length;
        boolean abbreviated = width - tighten > 51;
        if (abbreviated) {
            width += Integer.parseInt(GLYPHS.getProperty(Integer.toString('…')));
            while (width - Math.min(tighten, end) > 51) width -= advances[--end];
            tighten = Math.min(tighten, end);
        }
        var label = Component.text().font(font("narrow_" + y)).color(CREAM);
        for (int i = 0; i < end; i++) {
            label.append(Component.text(Character.toString(glyphs[i])));
            if (i < tighten) label.append(UiFont.space(-1));
        }
        if (abbreviated) label.append(Component.text("…"));
        width -= tighten;
        return at(x + (55 - width) / 2, label.build(), width);
    }

    static Component controls(int rows, int page, int pages, int coins, Language language, Component count) {
        int row = rows / 2 - 1;
        int buttons = pages == 1 ? 0 : page == 0 ? 1 : page == pages - 1 ? 3 : 2;
        int y = 17 + row * 36;
        var layers = Component.text().append(sprite(115, 544 + row * 4 + buttons, 54));
        var amount = Integer.toString(coins);
        if (amount.length() > 6) {
            var numbers = NumberFormat.getCompactNumberInstance(language.locale(), NumberFormat.Style.SHORT);
            numbers.setRoundingMode(RoundingMode.DOWN);
            amount = numbers.format(coins).replaceAll("[\\s\\p{Z}.]", "");
        }
        layers.append(small(128, y + 6, UiFont.capitals(amount, UiFont.LABEL_LETTERS), GOLD));
        if (pages == 1) {
            var label = Component.text(plain(count), CREAM);
            layers.append(body(142 - UiFont.width(label) / 2, y + 23, label));
        } else {
            var label = (page + 1) + "/" + pages;
            layers.append(small(142 - label.length() * 2, y + 24, label, CREAM));
        }
        return layers.build();
    }

    static Component quote(UnlockableKit kit, Component name, Language language, int price, int balance) {
        int portrait = Integer.parseInt(GLYPHS.getProperty(kit.item()));
        long left = (long) balance - price;
        var label = plain(name);
        while (label.length() > 1 && UiFont.width(Component.text(label)) > 96) {
            label = label.substring(0, label.offsetByCodePoints(label.length(), -1));
        }
        var layers = Component.text().append(sprite(11, 384 + portrait, 50))
                .append(body(66, 23, Component.text(label, CREAM)))
                .append(body(76, 44, Component.text(price, GOLD)))
                .append(body(76, 67, Component.text(Math.abs(left), TextColor.color(left >= 0 ? 0x97e2ad : 0xffc4aa))))
                .append(body(93, 112, Component.text(balance, GOLD)));
        return UiFont.overlaid(SCREEN, glyph(32 + language(language) * 2 + (left < 0 ? 1 : 0)), layers.build());
    }

    private static String plain(Component name) {
        var text = new StringBuilder();
        PlainTextComponentSerializer.plainText().serialize(name).codePoints().forEach(code ->
                text.appendCodePoint(code == ' ' || GLYPHS.containsKey(Integer.toString(code)) ? code : '?'));
        return text.toString();
    }

    private static Key font(String name) {
        return Key.key("blockcraft", "kits/" + name);
    }

    private static char glyph(int offset) {
        return (char) (0xe000 + offset);
    }

    private static Component sprite(int x, int offset, int width) {
        return at(x, Component.text(glyph(offset), NamedTextColor.WHITE).font(SCREEN), width + 1);
    }

    private static Component small(int x, int y, String value, TextColor color) {
        return at(x, Component.text(value, color).font(font("small_" + y)), UiFont.LABEL_ADVANCE * value.length());
    }

    private static Component body(int x, int y, Component label) {
        return at(x, label.font(font("body_" + y)), UiFont.width(label));
    }

    private static Component at(int x, Component layer, int advance) {
        return UiFont.space(x - 8).append(layer).append(UiFont.space(8 - x - advance));
    }
}

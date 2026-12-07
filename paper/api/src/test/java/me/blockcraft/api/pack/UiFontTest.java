package me.blockcraft.api.pack;

import com.google.gson.JsonParser;
import me.blockcraft.api.presentation.HitMarker;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** The code's idea of the pack's font must match the font the pack ships. */
public class UiFontTest {

    private static final Path FONT = Path.of("../../resourcepack/src/assets/blockcraft/font/ui.json");
    private static final Path RANKS = Path.of("../../luckperms/ranks.json");
    private static final String BADGE = "meta.badge.";

    @Test
    public void menuPlaquesFitAndCentreTheLocalizedTitleUsingThePackedWidths() throws IOException {
        var title = fontAdvances("menu/title");
        var supported = new HashMap<>(fontAdvances("text"));
        supported.put((int) '–', UiFont.width(Component.text("–")));
        assertEquals(supported, title);
        var fonts = Map.of(UiFont.KEY, fontAdvances("ui"), Key.key("blockcraft", "menu/title"), title,
                Key.key("blockcraft", "navigator/screen"), fontAdvances("navigator/screen"));
        record Example(String title, String label, int middles) {}
        for (var example : List.of(new Example("Überblick", "Überblick", 2), new Example("2015–16", "2015–16", 2),
                new Example("Achievements", "Achievements", 3), new Example("Level · Your Progress", "Level · Your Progress", 5),
                new Example("W".repeat(50), "W".repeat(23) + "…", 6))) {
            var rendered = UiFont.plaqueTitle(Component.text("» ").append(Component.text(example.title())));
            String glyphs = PlainTextComponentSerializer.plainText().serialize(rendered);
            assertEquals(example.label(), glyphs.replaceAll("\\p{Co}", ""));
            assertEquals(example.middles(), glyphs.chars().filter(glyph -> glyph == '\uE008').count());
            int textWidth = UiFont.width(Component.text(example.label()));
            assertEquals((176 - textWidth) / 2 - 8 + textWidth, width(rendered, null, fonts));
        }
        var fallback = Component.text("Map 東京");
        assertEquals(fallback, UiFont.plaqueTitle(fallback));
    }

    @Test
    public void configuredLabelsKeepTheCursorInPlaceForPunctuationWhitespaceAndSupplementaryCharacters() throws IOException {
        var fonts = new HashMap<Key, Map<Integer, Integer>>();
        for (String name : new String[] {"ui", "tiles", "label_wide_1", "label_large_1"}) {
            fonts.put(Key.key("blockcraft", name), fontAdvances(name));
        }
        var labels = Map.of("PvP / + " + Character.toString(0x1F409), "PVP / + ?",
                "Köpfe & Co", "KÖPFE & CO", "A\nB\tC\u00a0D", "A B C D");
        for (var shape : MenuTile.Shape.values()) {
            var tile = new MenuTile.Placement(shape == MenuTile.Shape.WIDE ? 14 : 12, MenuTile.DUELL, shape);
            for (var label : labels.entrySet()) {
                var rendered = UiFont.tile(tile, Component.text(label.getKey()));
                assertEquals(label.getValue(), PlainTextComponentSerializer.plainText().serialize(rendered).replaceAll("\\p{Co}", ""));
                assertEquals(label.getKey(), 0, width(rendered, null, fonts));
            }
        }
    }

    /** A vote card's count and the frame of the viewer's own card are drawn in every row a large tile can start in. */
    @Test
    public void aLargeTilesNoteAndFrameKeepTheCursorInPlace() throws IOException {
        for (int row = 0; row + MenuTile.Shape.LARGE.rows() <= 6; row++) {
            var fonts = new HashMap<Key, Map<Integer, Integer>>();
            for (String name : new String[] {"ui", "tiles", "label_note_" + row}) {
                fonts.put(Key.key("blockcraft", name), fontAdvances(name));
            }
            var tile = new MenuTile.Placement(row * 9 + 3, MenuTile.STERNENFRONT_MAP_CHANCE, MenuTile.Shape.LARGE);
            assertEquals(0, width(UiFont.note(tile, "VORN: 12", NamedTextColor.GOLD), null, fonts));
            assertEquals(0, width(UiFont.selected(tile), null, fonts));
        }
    }

    @Test
    public void overlaysKeepTheCursorInPlace() throws IOException {
        var fonts = Map.of(UiFont.KEY, fontAdvances("ui"));
        for (var overlay : UiFont.Overlay.values()) {
            assertEquals(overlay.name(), 0, width(UiFont.overlaid(overlay, Component.empty()), null, fonts));
        }
    }

    @Test
    public void everyChestHeightLeavesTilesAtTheSameOriginAcrossAllThreePanelStyles() throws IOException {
        var fonts = Map.of(UiFont.KEY, fontAdvances("ui"), Key.key("blockcraft", "menu/screen"), fontAdvances("menu/screen"));
        for (int rows = 1; rows <= 6; rows++) {
            assertEquals(0, width(UiFont.menuTitle(rows, false, false, Component.empty()), null, fonts));
            assertEquals(0, width(UiFont.menuTitle(rows, true, false, Component.empty()), null, fonts));
            assertEquals(0, width(UiFont.menuTitle(rows, true, true, Component.empty()), null, fonts));
        }
    }

    /** The client centres a subtitle by its measured width, so marks laid over the crosshair must take no room at all. */
    @Test
    public void crosshairMarksLeaveTheCursorWhereTheyFoundIt() throws IOException {
        var fonts = Map.of(UiFont.KEY, fontAdvances("ui"));
        for (int first : new int[] {0xE228, 0xE250}) {
            for (char glyph = (char) first; fonts.get(UiFont.KEY).containsKey((int) glyph); glyph++) {
                assertEquals(Integer.toHexString(glyph), 0, width(UiFont.centredBehind(glyph), null, fonts));
            }
        }
        for (var marker : HitMarker.values()) {
            for (var size : HitMarker.Size.values()) {
                assertEquals(marker + " " + size, 0, width(marker.centredBehind(size), null, fonts));
            }
        }
    }

    /**
     * The title's origin is the corner of the crosshair's middle pixel on one side or the other, depending on whether the
     * GUI's size is even or odd, so each half-size hit mark mirrors itself across the corner of its cell that lands there.
     * Only the headshot's diamond, above the crosshair, breaks the mirror from top to bottom.
     */
    @Test
    public void halfSizeHitMarksMirrorAcrossTheTitlesOrigin() throws IOException {
        var marks = ImageIO.read(FONT.getParent().getParent().resolve("textures/font/crosshair_marks_half.png").toFile());
        int headshot = PlainTextComponentSerializer.plainText().serialize(HitMarker.HEADSHOT.centredBehind(HitMarker.Size.HALF))
                .chars().filter(glyph -> glyph >= 0xE270 && glyph < 0xE800).findFirst().orElseThrow() - 0xE270;
        for (int cell = 0; cell < marks.getWidth() / 64; cell++) {
            for (int x = 0; x < 64; x++) {
                for (int y = 0; y < 64; y++) {
                    int texel = visible(marks, cell * 64 + x, y);
                    assertEquals("cell " + cell + " at " + x + "," + y, texel, visible(marks, cell * 64 + 63 - x, y));
                    if (cell != headshot) {
                        assertEquals("cell " + cell + " at " + x + "," + y, texel, visible(marks, cell * 64 + x, 63 - y));
                    }
                }
            }
        }
    }

    private static int visible(BufferedImage image, int x, int y) {
        int argb = image.getRGB(x, y);
        return argb >>> 24 > 1 ? argb : 0;
    }

    @Test
    public void ventWindowGlyphsLaidOverTheMeterTakeNoRoom() throws IOException {
        var fonts = Map.of(UiFont.KEY, fontAdvances("ui"));
        int meter = fonts.get(UiFont.KEY).get(0xE240);
        for (char glyph = '\uE260'; glyph <= '\uE264'; glyph++) {
            assertEquals(Integer.toHexString(glyph), 0, width(UiFont.over(glyph, meter), null, fonts));
        }
    }

    @Test
    public void aMarkBesideALineStartsAtTheLinesMiddleAndTakesNoRoom() throws IOException {
        var fonts = Map.of(UiFont.KEY, fontAdvances("ui"));
        var line = Component.text("Posten A gesichert");
        var joined = UiFont.centredOn(line, UiFont.centredBehind('\uE250'));
        var parts = joined.children();
        assertEquals(96 / 2, width(parts.getFirst(), null, fonts));
        assertEquals(0, width(Component.empty().append(parts.get(0)).append(parts.get(1)).append(parts.get(2)), null, fonts));
        assertEquals(UiFont.measured(line), parts.getLast());
    }

    /** A player's pack may change the vanilla letters, so the server counts the pack's own copy of them, letter by letter. */
    @Test
    public void theServerCountsEveryLetterOfTheTextFontAsWideAsThePackDrawsIt() throws IOException {
        var advances = fontAdvances("text");
        assertTrue(advances.keySet().containsAll(List.of((int) 'A', (int) '»', (int) 'ß')));
        advances.forEach((codepoint, advance) ->
                assertEquals(Character.toString(codepoint), (int) advance, UiFont.width(Component.text(Character.toString(codepoint)))));
    }

    private static int width(Component component, Key inherited, Map<Key, Map<Integer, Integer>> fonts) {
        Key font = component.font() == null ? inherited : component.font();
        int width = 0;
        if (component instanceof TextComponent text) {
            for (int codepoint : text.content().codePoints().toArray()) {
                Integer advance = fonts.getOrDefault(font, Map.of()).get(codepoint);
                assertNotNull(font + " glyph " + Integer.toHexString(codepoint), advance);
                width += advance;
            }
        }
        for (var child : component.children()) {
            width += width(child, font, fonts);
        }
        return width;
    }

    private static Map<Integer, Integer> fontAdvances(String name) throws IOException {
        var advances = new HashMap<Integer, Integer>();
        var font = JsonParser.parseString(Files.readString(FONT.resolveSibling(name + ".json"))).getAsJsonObject();
        for (var entry : font.getAsJsonArray("providers")) {
            var provider = entry.getAsJsonObject();
            if (provider.get("type").getAsString().equals("space")) {
                provider.getAsJsonObject("advances").entrySet().forEach(space ->
                        advances.putIfAbsent(space.getKey().codePointAt(0), space.getValue().getAsInt()));
                continue;
            }
            if (provider.get("type").getAsString().equals("reference")) {
                continue;
            }
            String file = provider.get("file").getAsString().substring("blockcraft:".length());
            var image = ImageIO.read(FONT.getParent().getParent().resolve("textures/" + file).toFile());
            var rows = provider.getAsJsonArray("chars");
            int cellHeight = image.getHeight() / rows.size();
            double scale = provider.get("height").getAsDouble() / cellHeight;
            for (int row = 0; row < rows.size(); row++) {
                var codepoints = rows.get(row).getAsString().codePoints().toArray();
                int cellWidth = image.getWidth() / codepoints.length;
                for (int column = 0; column < codepoints.length; column++) {
                    int inkWidth = 0;
                    for (int x = 0; x < cellWidth; x++) {
                        for (int y = 0; y < cellHeight; y++) {
                            if ((image.getRGB(column * cellWidth + x, row * cellHeight + y) >>> 24) != 0) {
                                inkWidth = x + 1;
                            }
                        }
                    }
                    if (codepoints[column] != 0) {
                        advances.putIfAbsent(codepoints[column], (int) Math.round(inkWidth * scale) + 1);
                    }
                }
            }
        }
        return advances;
    }

    @Test
    public void everyGlyphTheCodeUsesIsInThePacksFont() throws IOException {
        var bitmaps = new HashSet<Character>();
        var advances = new HashMap<Character, Integer>();
        for (var provider : JsonParser.parseString(Files.readString(FONT)).getAsJsonObject().getAsJsonArray("providers")) {
            var json = provider.getAsJsonObject();
            switch (json.get("type").getAsString()) {
                case "bitmap" -> json.getAsJsonArray("chars").forEach(row -> row.getAsString().chars().forEach(c -> bitmaps.add((char) c)));
                case "space" -> json.getAsJsonObject("advances").entrySet()
                        .forEach(entry -> advances.put(entry.getKey().charAt(0), entry.getValue().getAsInt()));
                default -> throw new IllegalStateException("Unexpected provider " + json);
            }
        }
        for (var icon : Icon.values()) {
            assertTrue(icon.name(), bitmaps.contains(icon.glyph()));
        }
        for (int pixels : new int[] {-8, -169, 1, 255, -255, 256, -600}) {
            assertEquals(pixels, width(UiFont.shift(pixels), advances));
        }
    }

    @Test
    public void everyRankBadgeIsInThePacksFont() throws IOException {
        var bitmaps = new HashSet<Character>();
        for (var provider : JsonParser.parseString(Files.readString(FONT)).getAsJsonObject().getAsJsonArray("providers")) {
            var json = provider.getAsJsonObject();
            if (json.get("type").getAsString().equals("bitmap")) {
                json.getAsJsonArray("chars").forEach(row -> row.getAsString().chars().forEach(c -> bitmaps.add((char) c)));
            }
        }
        var badges = new HashMap<String, String>();
        JsonParser.parseString(Files.readString(RANKS)).getAsJsonObject().getAsJsonObject("groups").entrySet()
                .forEach(group -> group.getValue().getAsJsonObject().getAsJsonArray("nodes").forEach(node -> {
                    String key = node.getAsJsonObject().get("key").getAsString();
                    if (key.startsWith(BADGE)) {
                        badges.put(group.getKey(), key.substring(BADGE.length()));
                    }
                }));
        assertFalse("no badges in " + RANKS, badges.isEmpty());
        badges.forEach((group, glyph) ->
                assertTrue(group + "'s badge", glyph.length() == 1 && bitmaps.contains(glyph.charAt(0))));
    }

    private static int width(String glyphs, Map<Character, Integer> advances) {
        int width = 0;
        for (char glyph : glyphs.toCharArray()) {
            assertTrue("space glyph " + Integer.toHexString(glyph), advances.containsKey(glyph));
            width += advances.get(glyph);
        }
        return width;
    }
}

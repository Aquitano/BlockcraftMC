package me.blockcraft.common.message;

import me.blockcraft.common.network.NetworkConfig;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class MessagesTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void sharedAnnouncementsUseTheGamePrefixAndKeepTheNetworkPalette() throws Exception {
        var shared = load("shared", """
                prefix: '<blue>Blockcraft <gray>» '
                joined: '<prefix><white><player> joined'
                """);
        var game = load("game", "prefix: '<quicksg>QuickSG <gray>» '");
        var themed = shared.with(Placeholder.parsed("quicksg", "<gold>"));
        var player = Placeholder.component("player", Component.text("Builder"));

        assertEquals(MiniMessage.miniMessage().deserialize("<gold>QuickSG <gray>» <white>Builder joined"),
                themed.prefixedLike(game).get("joined", player));
        assertEquals(MiniMessage.miniMessage().deserialize("<blue>Blockcraft <gray>» <white>Builder joined"),
                themed.get("joined", player));
    }

    @Test
    public void picksOneLocalizedLineWithTheSamePrefixAndPlaceholders() throws Exception {
        var messages = load("choices", """
                prefix: '<blue>Blockcraft <gray>» '
                choices:
                  - '<prefix><white>Hello <player>'
                  - '<prefix><white>Welcome <player>'
                """);
        var player = Placeholder.unparsed("player", "<Builder>");
        var mini = MiniMessage.miniMessage();
        var expected = List.of(
                mini.deserialize("<blue>Blockcraft <gray>» <white>Hello <player>", player),
                mini.deserialize("<blue>Blockcraft <gray>» <white>Welcome <player>", player));

        assertTrue(expected.contains(messages.pick("choices", player)));
        assertEquals(2, messages.getLines("choices", player).size());
    }

    @Test
    public void aServerEditedScalarOverridesTheBundledChoiceList() throws Exception {
        var directory = folder.newFolder("override").toPath();
        Files.writeString(directory.resolve("messages.yml"), "greeting: '<green>My own <player>'");
        var messages = Messages.load(directory, () -> new ByteArrayInputStream("""
                greeting:
                  - '<blue>Hello <player>'
                  - '<blue>Welcome <player>'
                """.getBytes(StandardCharsets.UTF_8)));
        var player = Placeholder.unparsed("player", "Builder");

        assertEquals(messages.get("greeting", player), messages.pick("greeting", player));
    }

    @Test
    public void sharedItemTextKeepsBothFormattedArgumentsAndAReadableFallback() throws Exception {
        var directory = folder.newFolder("client-selected").toPath();
        Files.writeString(directory.resolve("messages.yml"), "name: '<green>Eigener Text'");
        var messages = Messages.load(directory,
                () -> new ByteArrayInputStream("name: '<blue>Deutsch'\nsame: 'Blockcraft'".getBytes(StandardCharsets.UTF_8)),
                () -> new ByteArrayInputStream("name: '<gold>English'\nsame: 'Blockcraft'".getBytes(StandardCharsets.UTF_8)));

        assertEquals(Component.translatable("blockcraft.selected_language").fallback("%1$s / %2$s")
                        .arguments(messages.get("name"), messages.forLanguage(Language.ENGLISH).get("name")),
                messages.clientSelected("name", " / "));
        assertEquals(Component.text("Blockcraft"), messages.clientSelected("same", " / "));
    }

    @Test
    public void sharedClickHintsFollowTheCatalogLanguageAndKeepTheirColors() throws Exception {
        var path = folder.getRoot().toPath();
        var palette = NetworkConfig.load(path).tags();
        String hints = "hint: '<left>1 <right>2 <click>3'";
        var messages = Messages.load(path, () -> yaml(hints), () -> yaml(hints), palette);
        var mini = MiniMessage.miniMessage();

        var german = mini.deserialize("<green>Linksklick <dark_gray>· <gray>1 <yellow>Rechtsklick <dark_gray>· <gray>2 <green>Klicken <dark_gray>· <gray>3").compact();
        var english = mini.deserialize("<green>Left click <dark_gray>· <gray>1 <yellow>Right click <dark_gray>· <gray>2 <green>Click <dark_gray>· <gray>3").compact();
        assertEquals(german, messages.get("hint").compact());
        assertEquals(english, messages.forLanguage(Language.ENGLISH).get("hint").compact());
        assertEquals(german, mini.deserialize("<left>1 <right>2 <click>3", palette).compact());
    }

    @Test
    public void sharedLoreKeepsLineOrderAndOmitsASlashWhenOneLanguageHasAnExtraLine() throws Exception {
        var messages = Messages.load(folder.newFolder("shared-lore").toPath(),
                () -> new ByteArrayInputStream("lore: ['Erste Zeile', 'Zusatz']".getBytes(StandardCharsets.UTF_8)),
                () -> new ByteArrayInputStream("lore: ['First line']".getBytes(StandardCharsets.UTF_8)));
        var lore = messages.clientSelectedLines("lore", " / ");

        assertEquals(List.of(
                Component.translatable("blockcraft.selected_language").fallback("%1$s / %2$s")
                        .arguments(Component.text("Erste Zeile"), Component.text("First line")),
                Component.translatable("blockcraft.selected_language").fallback("%1$s")
                        .arguments(Component.text("Zusatz"), Component.empty())), lore);
    }

    @Test
    public void explicitLanguageWinsAndUnknownClientLanguagesFallBackToGerman() {
        assertEquals(Language.GERMAN, Language.resolve(Optional.of("de"), Locale.UK));
        assertEquals(Language.ENGLISH, Language.resolve(Optional.of("en"), Locale.GERMANY));
        assertEquals(Language.ENGLISH, Language.resolve(Optional.empty(), Locale.UK));
        assertEquals(Language.GERMAN, Language.resolve(Optional.empty(), Locale.JAPAN));
        assertEquals(Language.GERMAN, Language.resolve(Optional.empty(), null));
    }

    @Test
    public void englishLoadsItsOwnOverridesAndUsesGermanOverridesForMissingKeys() throws Exception {
        var directory = folder.newFolder("languages").toPath();
        Files.writeString(directory.resolve("messages.yml"), "missing: 'Eigener Text'");
        Files.writeString(directory.resolve("messages.en.yml"), "edited: 'Custom text'");
        var messages = Messages.load(directory,
                () -> yaml("welcome: 'Hallo <player>'\nmissing: 'Standard'\nedited: 'Deutsch'"),
                () -> yaml("welcome: 'Hello <player>'\nedited: 'Original'"));
        var english = messages.forLanguage(Language.ENGLISH);

        assertEquals(Component.text("Hello Builder"), english.get("welcome", Placeholder.unparsed("player", "Builder")));
        assertEquals("Eigener Text", english.raw("missing"));
        assertEquals("Custom text", english.raw("edited"));
        assertEquals("Deutsch", messages.raw("edited"));
        assertEquals("Hallo <player>", messages.raw("welcome"));
    }

    private ByteArrayInputStream yaml(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private Messages load(String directory, String yaml) throws Exception {
        return Messages.load(folder.newFolder(directory).toPath(),
                () -> new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));
    }
}

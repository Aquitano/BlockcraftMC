package me.blockcraft.common.chat;

import me.blockcraft.common.config.YamlFile;
import org.junit.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatFilterTest {

    private static final ChatFilter FILTER = ChatFilter.fromYaml(bundledLists(), List.of("BlockcraftMC.net"));

    @Test
    public void everydayChatIsNoAdvertisement() {
        assertFalse(FILTER.isAdvertisement("ok.denke ich", false));
        assertFalse(FILTER.isAdvertisement("hmm...toll", false));
        assertFalse(FILTER.isAdvertisement("und eine runde noch", false));
        assertFalse(FILTER.isAdvertisement("kommt auf play.BlockcraftMC.net", false));
        assertFalse(FILTER.isAdvertisement("wir starten um 12:20", false));
        assertFalse(FILTER.isAdvertisement("kaufe 64 32 16 8", false));
        assertFalse(FILTER.isAdvertisement("3 2 1 0 go", false));
        assertFalse(FILTER.isAdvertisement("naja...es geht", false));
        assertFalse(FILTER.isAdvertisement("ja.es war", false));
        assertFalse(FILTER.isAdvertisement("knapp...gg", false));
    }

    @Test
    public void namesAreNoInsults() {
        assertFalse(FILTER.hasBlockedWord("Sebastian kommt gleich", false));
    }

    @Test
    public void colourCodesDoNotHideWhatReadersSee() {
        assertTrue(FILTER.hasBlockedWord("fic&rken", true));
        assertTrue(FILTER.hasBlockedWord("hu&cren&Lsohn", true));
        assertTrue(FILTER.isAdvertisement("play.example.n&ret", true));
        assertTrue(FILTER.isAdvertisement("play.example.n&#abcdefet", true));
        assertTrue(FILTER.isAdvertisement("connect 85.214&r.3.9", true));
    }

    @Test
    public void literalColourCodesAreReadAsTyped() {
        assertFalse(FILTER.hasBlockedWord("L&F2P", false));
        assertFalse(FILTER.isAdvertisement("app.n&ret", false));
        assertTrue(FILTER.hasBlockedWord("L&F2P", true));
        assertTrue(FILTER.isAdvertisement("app.n&ret", true));
    }

    @Test
    public void otherServersAreAdvertisements() {
        assertTrue(FILTER.isAdvertisement("kommt auf play.gommehd.net", false));
        assertTrue(FILTER.isAdvertisement("blockcraft.de ist besser", false));
        assertTrue(FILTER.isAdvertisement("connect 85,214,3,9", false));
        assertTrue(FILTER.isAdvertisement("connect 85 . 214 . 3 . 9", false));
        assertTrue(FILTER.isAdvertisement("join discord.gg/abcdef", false));
        assertTrue(FILTER.isAdvertisement("play.example.gg", false));
        assertTrue(FILTER.isAdvertisement("mc.example.at", false));
        assertTrue(FILTER.isAdvertisement("mc.example.io", false));
        assertTrue(FILTER.isAdvertisement("mc.example.xyz", false));
        assertTrue(FILTER.isAdvertisement("join myserver:25565", false));
    }

    @Test
    public void theNetworksOwnAddressesAreNoAdvertisement() {
        var filter = ChatFilter.fromYaml(bundledLists(), List.of("mc.example.org", "https://shop.example.org"));

        assertFalse(filter.isAdvertisement("kommt auf mc.example.org", false));
        assertFalse(filter.isAdvertisement("ränge gibt es auf shop.example.org", false));
        assertTrue(filter.isAdvertisement("kommt auf play.example.net", false));
        assertTrue(filter.isAdvertisement("kommt auf notmc.example.org", false));
        assertTrue(filter.isAdvertisement("kommt auf mc.example.org.ru", false));
    }

    private static Map<String, Object> bundledLists() {
        try (var in = Files.newInputStream(Path.of("src/main/resources/chat-filter.yml"))) {
            return YamlFile.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

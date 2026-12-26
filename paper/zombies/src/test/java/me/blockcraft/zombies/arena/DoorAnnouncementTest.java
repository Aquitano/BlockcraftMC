package me.blockcraft.zombies.arena;

import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.List;
import java.util.Optional;

import static org.junit.Assert.assertTrue;

public final class DoorAnnouncementTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void theRoomAndBothPassageNamesUseTheRecipientsLanguage() {
        var messages = Messages.load(folder.getRoot().toPath(),
                () -> getClass().getResourceAsStream("/messages.yml"),
                () -> getClass().getResourceAsStream("/messages.en.yml"));
        var door = new ArenaMap.Door("gate", null, 0, List.of("yard", "power"));
        var plain = PlainTextComponentSerializer.plainText();
        var english = messages.forLanguage(Language.ENGLISH);
        var opened = plain.serialize(door.openedAnnouncement(english, Optional.of("power"), "Alex"));
        var linked = plain.serialize(door.openedAnnouncement(english, Optional.empty(), "Alex"));
        var german = plain.serialize(door.openedAnnouncement(messages, Optional.empty(), "Alex"));

        assertTrue(opened.contains("Generator room"));
        assertTrue(linked.contains("Yard") && linked.contains("Generator room"));
        assertTrue(german.contains(plain.serialize(messages.get("room.power"))) && !german.contains("Generator room"));
    }
}

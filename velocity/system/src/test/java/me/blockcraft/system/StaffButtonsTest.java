package me.blockcraft.system;

import me.blockcraft.common.message.Messages;
import me.blockcraft.system.StaffButtons.Button;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.Test;

import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

public class StaffButtonsTest {

    @Test
    public void aViewerOnlyGetsTheButtonsTheyMayRun() throws Exception {
        var proxy = new FakeProxy();
        var supporter = proxy.join("Supporter", SystemPermissions.TEAM);
        var moderator = proxy.join("Moderator", SystemPermissions.TEAM, SystemPermissions.GOTO);
        var messages = Messages.load(Files.createTempDirectory("staff-buttons"), () -> getClass().getResourceAsStream("/messages.yml"));
        var buttons = new StaffButtons(messages);

        assertEquals(buttons.of(supporter, "Target", Button.WHOIS), buttons.of(supporter, "Target", Button.GOTO, Button.WHOIS));
        assertNotEquals(buttons.of(moderator, "Target", Button.WHOIS), buttons.of(moderator, "Target", Button.GOTO, Button.WHOIS));
    }

    @Test
    public void aNoticeFromPaperLosesTheButtonsWhoseProxyCommandTheViewerIsRefused() {
        var chatFilter = Component.text("Hit")
                .append(Component.space().append(Component.text("[Goto]").clickEvent(ClickEvent.runCommand("/goto Target"))))
                .append(Component.space().append(Component.text("[Mute]").clickEvent(ClickEvent.suggestCommand("/tempmute Target "))));
        var anticheat = Component.text("Fly").append(Component.space())
                .append(Component.text("[Goto]").clickEvent(ClickEvent.runCommand("/goto Target")));
        var gson = GsonComponentSerializer.gson();
        var plain = PlainTextComponentSerializer.plainText();

        assertEquals("Hit [Mute]", plain.serialize(StaffButtons.withoutRefused(gson.deserialize(gson.serialize(chatFilter)), "goto"::equals)));
        assertEquals("Fly", plain.serialize(StaffButtons.withoutRefused(gson.deserialize(gson.serialize(anticheat)), "goto"::equals)));
        assertEquals("Hit [Goto] [Mute]", plain.serialize(StaffButtons.withoutRefused(chatFilter, command -> false)));

        var wholeLine = Component.text("Fly").clickEvent(ClickEvent.runCommand("/goto Target"));
        assertNull(StaffButtons.withoutRefused(gson.deserialize(gson.serialize(wholeLine)), "goto"::equals).clickEvent());
        var translated = Component.translatable("notice", Component.text("Grim"), Component.text("Fly").append(Component.space())
                .append(Component.text("[Goto]").clickEvent(ClickEvent.runCommand("/goto Target"))));
        var argument = ((TranslatableComponent) StaffButtons.withoutRefused(gson.deserialize(gson.serialize(translated)), "goto"::equals))
                .arguments().get(1).asComponent();
        assertEquals("Fly", plain.serialize(argument));
    }
}

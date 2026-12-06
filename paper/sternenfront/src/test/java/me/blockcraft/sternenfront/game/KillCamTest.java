package me.blockcraft.sternenfront.game;

import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.junit.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.assertTrue;

public class KillCamTest {

    private static final int SMALLEST_GUI_WIDTH = 426;

    @Test
    public void theWatchingLineFitsTheSmallestGuiWithTheWidestNameHealthAndCountdown() {
        for (var file : List.of("/messages.yml", "/messages.en.yml")) {
            var key = file.equals("/messages.yml") ? "german" : "other";
            var messages = Messages.load(Path.of("/nonexistent-kill-cam-test"), () -> getClass().getResourceAsStream(file),
                    Placeholder.parsed("muted", ""), Placeholder.parsed("dark", ""), Placeholder.parsed("accent", ""),
                    Placeholder.parsed("success", ""));
            for (var stage : Deployment.Stage.values()) {
                var wait = messages.get("killcam.wait." + stage.name().toLowerCase(Locale.ROOT), Formatter.number("seconds", 99));
                var line = messages.get("killcam.watching", Placeholder.component("killer", Component.text("W".repeat(16))),
                        Formatter.number("health", 999), Placeholder.component("wait", wait), Placeholder.component("key", messages.get("killcam.sneak-key." + key)));
                assertTrue(file + " " + stage + " " + UiFont.width(line), UiFont.width(line) <= SMALLEST_GUI_WIDTH);
            }
        }
    }
}

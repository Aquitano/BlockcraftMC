package me.blockcraft.api.dialog;

import me.blockcraft.api.settings.PaperLanguage;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import me.blockcraft.api.BlockcraftApi;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/** What a player new to the network sees once: the rules, the way to their settings and what the resource pack does. */
public final class WelcomeDialog {

    private WelcomeDialog() {
    }

    public static void open(Player player, Component rules) {
        var messages = PaperLanguage.messages(BlockcraftApi.get().messages(), player);
        Consumer<Player> back = previous -> open(previous, rules);
        var dialog = Dialogs.create(messages.get("welcome.title"),
                List.of(
                        DialogBody.plainMessage(messages.get("welcome.intro")),
                        DialogBody.plainMessage(rules),
                        DialogBody.plainMessage(messages.get("welcome.pack"))),
                List.of(),
                Dialogs.actions(List.of(
                                Dialogs.button(messages.get("welcome.settings"),
                                        settings -> new SettingsDialog(settings, Optional.of(back)).open(settings)),
                                Dialogs.button(messages.get("welcome.pack-details"), pack -> PackDialog.open(pack, back))),
                        Dialogs.button(messages.get("welcome.start"))));
        Dialogs.show(player, dialog);
    }
}

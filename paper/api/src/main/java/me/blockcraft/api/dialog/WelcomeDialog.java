package me.blockcraft.api.dialog;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Language;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

/** What a player new to the network sees once: the rules, the way to their settings and what the resource pack does. */
public final class WelcomeDialog {

    private WelcomeDialog() {
    }

    public static void open(Player player, Component rules) {
        open(player, ignored -> rules);
    }

    public static void open(Player player, Function<Language, Component> rules) {
        Dialogs.show(player, create(player, rules));
    }

    public static Dialog create(Player player, Function<Language, Component> rules) {
        var language = PaperLanguage.of(player);
        var messages = BlockcraftApi.get().messages().forLanguage(language);
        Consumer<Player> back = previous -> open(previous, rules);
        return Dialogs.create(messages.get("welcome.title"),
                List.of(
                        DialogBody.plainMessage(messages.get("welcome.intro")),
                        DialogBody.plainMessage(rules.apply(language)),
                        DialogBody.plainMessage(messages.get("welcome.pack"))),
                List.of(),
                Dialogs.actions(List.of(
                                Dialogs.button(messages.get("welcome.settings"),
                                        settings -> new SettingsDialog(settings, Optional.of(back)).open(settings)),
                                Dialogs.button(messages.get("welcome.pack-details"), pack -> PackDialog.open(pack, back))),
                        Dialogs.button(messages.get("welcome.start"))));
    }
}

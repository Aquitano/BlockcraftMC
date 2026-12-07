package me.blockcraft.zombies.menu;

import io.papermc.paper.registry.data.dialog.body.DialogBody;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.dialog.Dialogs;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

public final class GuideDialog {

    private final Messages messages;

    public GuideDialog(Messages messages) {
        this.messages = messages;
    }

    /** The rules, then the {@code notes} the player has found. */
    public void show(Player player, List<DialogBody> notes) {
        var localized = PaperLanguage.messages(messages, player);
        var body = new ArrayList<DialogBody>(localized.getLines("guide.body").stream().map(DialogBody::plainMessage).toList());
        if (!notes.isEmpty()) {
            body.add(DialogBody.plainMessage(localized.get("guide.notes")));
            body.addAll(notes);
        }
        Dialogs.show(player, Dialogs.create(localized.get("guide.title"), body, List.of(),
                Dialogs.actions(List.of(), Dialogs.button(BlockcraftApi.get().messages().get("menu.close")))));
    }
}

package me.blockcraft.core.staff;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.dialog.Dialogs;
import me.blockcraft.api.settings.PaperLanguage;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.BooleanSupplier;

final class PlayerInfoDialog {

    private final Dialog dialog;

    PlayerInfoDialog(Player staff, Component title, List<Component> lines) {
        dialog = Dialogs.create(title, lines.stream().map(DialogBody::plainMessage).toList(), List.of(),
                DialogType.notice(Dialogs.button(PaperLanguage.messages(BlockcraftApi.get().messages(), staff).get("menu.close"))));
    }

    void open(Player player, BooleanSupplier eligible) {
        Dialogs.show(player, dialog, eligible);
    }
}

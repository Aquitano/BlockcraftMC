package me.blockcraft.archive.menu;

import me.blockcraft.common.message.Messages;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.menu.ListMenu;
import me.blockcraft.archive.exhibit.Exhibit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class ExhibitListMenu extends ListMenu<Exhibit> {

    private final ArchiveMenus menus;
    private final Messages messages;

    ExhibitListMenu(ArchiveMenus menus, Messages messages, Component title, List<Exhibit> exhibits, Consumer<Player> back) {
        super(rowsFor(exhibits.size()), title);
        this.menus = menus;
        this.messages = messages;
        backButton(back);
        show(exhibits);
    }

    @Override
    protected ItemStack icon(Exhibit exhibit) {
        var lore = new ArrayList<Component>();
        lore.add(messages.get("menu.exhibit.origin", Placeholder.unparsed("origin", exhibit.origin())));
        exhibit.year().ifPresent(year -> lore.add(messages.get("menu.exhibit.year",
                Placeholder.unparsed("year", Integer.toString(year)))));
        if (menus.suggested(exhibit)) {
            lore.add(messages.get("menu.suggestions.featured"));
        }
        lore.addAll(ArchiveMenus.text(messages, exhibit.description()));
        lore.add(messages.get(exhibit.checkpoints().size() == 1 ? "menu.exhibit.one-checkpoint" : "menu.exhibit.checkpoints",
                Formatter.number("count", exhibit.checkpoints().size())));
        lore.add(messages.get("menu.travel"));
        lore.add(messages.get("menu.exhibit.open"));
        var icon = exhibit.icon().isItem() ? exhibit.icon() : Material.PAPER;
        return Items.of(icon).name(messages.get("menu.exhibit.name", Placeholder.unparsed("exhibit", exhibit.name())))
                .lore(lore).hideAttributes().build();
    }

    @Override
    protected void onSelect(Player player, Exhibit exhibit, InventoryClickEvent event) {
        if (event.isLeftClick()) {
            menus.toArrival(player, exhibit);
        } else if (event.isRightClick()) {
            menus.openExhibit(player, exhibit.key(), this::open);
        }
    }
}

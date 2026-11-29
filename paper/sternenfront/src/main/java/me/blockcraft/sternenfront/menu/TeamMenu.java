package me.blockcraft.sternenfront.menu;

import me.blockcraft.api.item.Items;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.message.Messages;
import me.blockcraft.sternenfront.game.Faction;
import me.blockcraft.sternenfront.game.Teams;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;

/**
 * The Kolonien on the left, the Hegemonie on the right, each a card of four columns by five rows that the pack draws
 * with the faction's soldier; its tooltip says who is in it, and a click anywhere on it joins. The chest's title asks
 * for the choice beside the close button and says under the cards what happens without one. Without the pack, each
 * card is its banner between panes.
 */
public final class TeamMenu extends Menu {

    private static final int ROWS = 6;
    private static final int CARD_COLUMNS = 4;
    private static final int CARD_ROWS = 5;
    private static final Map<Integer, Faction> SLOTS = Map.of(9, Faction.KOLONIEN, 14, Faction.HEGEMONIE);
    /** The heading right of the close button and the line at the chest's foot. */
    private static final int HEADING_LEFT = 64;
    private static final int HEADING_TOP = 24;
    private static final int FOOT_TOP = 129;
    private static final int RIGHT = 168;
    private static final int CHEST_WIDTH = 176;

    private final Messages messages;
    private final Component title;
    private final BiConsumer<Player, Faction> choose;

    public TeamMenu(Messages messages, Teams teams, int capacity, BiConsumer<Player, Faction> choose) {
        super(ROWS, messages.get("faction.title"));
        this.messages = messages;
        this.title = messages.get("faction.title");
        this.choose = choose;
        closeButton(ToolbarButton.LEFT);
        SLOTS.forEach((slot, faction) -> {
            area(slot, CARD_COLUMNS, CARD_ROWS);
            var lore = new ArrayList<Component>();
            lore.add(messages.get("faction.size", Formatter.number("players", teams.size(faction)), Formatter.number("max", capacity)));
            teams.members(faction).stream().map(Bukkit::getOfflinePlayer).map(OfflinePlayer::getName)
                    .forEach(name -> lore.add(messages.get("faction.member", Placeholder.unparsed("player", String.valueOf(name)))));
            lore.add(messages.get("faction.join"));
            set(slot, Items.of(Material.valueOf(faction.blocks().name() + "_BANNER"))
                    .name(messages.get("faction." + faction.key() + ".name").colorIfAbsent(faction.text()))
                    .lore(lore).hideAttributes().build());
        });
    }

    @Override
    protected Optional<Component> screen() {
        String unchosen = plain("faction.screen.unchosen");
        return Optional.of(Component.text()
                .append(UiFont.menuTitle(ROWS, true, false, UiFont.overlaid(UiFont.Overlay.STERNENFRONT_FACTIONS, Component.empty())))
                .append(DeployScreen.labelAt(HEADING_LEFT, HEADING_TOP, plain("faction.screen.choose"), DeployScreen.WHITE, RIGHT - HEADING_LEFT))
                .append(DeployScreen.labelAt((CHEST_WIDTH - DeployScreen.labelWidth(unchosen)) / 2, FOOT_TOP, unchosen, DeployScreen.WHITE, CHEST_WIDTH))
                .append(title).build());
    }

    private String plain(String key) {
        return PlainTextComponentSerializer.plainText().serialize(messages.get(key));
    }

    @Override
    protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
        var faction = SLOTS.get(slot);
        if (faction != null) {
            choose.accept(player, faction);
            Menu.close(player);
        }
    }
}

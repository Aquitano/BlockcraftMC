package me.blockcraft.sternenfront.menu;

import me.blockcraft.api.item.Items;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.MenuTile;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.message.Messages;
import me.blockcraft.sternenfront.game.Blaster;
import me.blockcraft.sternenfront.game.CombatClass;
import me.blockcraft.sternenfront.game.Faction;
import me.blockcraft.sternenfront.game.Loadouts;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The lobby's look at the four roles as the shown faction fields them, as portrait cards; a click shows one and the
 * menu stays open. Under a divider, sunk into the panel so it reads as no choice, is what the shown role carries: its
 * blaster, its abilities on F and Q and its stats. Nothing is decided here: the deploy screen asks whom to fight as
 * and marks the role looked at last. A player without a faction yet sees the one that would seat them now, and the
 * banner in the toolbar says so.
 */
public final class ClassMenu extends Menu {

    private static final int ROWS = 6;
    static final List<Integer> SLOTS = List.of(18, 23, 27, 32);
    private static final int BLASTER_SLOT = 46;
    private static final List<Integer> ABILITY_SLOTS = List.of(48, 50);
    private static final int STATS_SLOT = 52;

    private final Messages messages;
    private final Loadouts loadouts;
    private final Faction faction;
    private final Supplier<CombatClass> selected;
    private final Supplier<Blaster> weapon;
    private final Consumer<Player> cycleWeapon;
    private final BiConsumer<Player, CombatClass> choose;

    public ClassMenu(Messages messages, Loadouts loadouts, Faction faction, boolean factionChosen, Supplier<CombatClass> selected,
                     BiConsumer<Player, CombatClass> choose, Supplier<Blaster> weapon, Consumer<Player> cycleWeapon) {
        super(ROWS, UiFont.overlaid(UiFont.Overlay.STERNENFRONT_CLASS, messages.get("class.title")));
        this.messages = messages;
        this.loadouts = loadouts;
        this.faction = faction;
        this.selected = selected;
        this.choose = choose;
        this.weapon = weapon;
        this.cycleWeapon = cycleWeapon;
        closeButton(ToolbarButton.LEFT);
        var name = Placeholder.component("faction", messages.get("faction." + faction.key() + ".name").colorIfAbsent(faction.text()));
        toolbar(ToolbarButton.MIDDLE, Items.of(Material.valueOf(faction.blocks().name() + "_BANNER")).name(messages.get("class.faction", name))
                .lore(messages.getLines(factionChosen ? "class.faction-chosen" : "class.faction-likely")).hideAttributes().build(), ignored -> { });
        var classes = CombatClass.values();
        for (int index = 0; index < classes.length; index++) {
            tile(SLOTS.get(index), tileOf(faction, classes[index]), MenuTile.Shape.WIDE, null);
        }
        refresh();
    }

    static MenuTile tileOf(Faction faction, CombatClass combatClass) {
        return MenuTile.valueOf("STERNENFRONT_" + faction.name() + "_" + combatClass.name());
    }

    private void refresh() {
        var current = selected.get();
        var classes = CombatClass.values();
        for (int index = 0; index < classes.length; index++) {
            boolean chosen = classes[index] == current;
            set(SLOTS.get(index), loadouts.roleCard(faction, classes[index], chosen,
                    List.of(messages.get(chosen ? "class.shown" : "class.show"))));
        }
        var blaster = loadouts.blaster(weapon.get());
        if (current.weapons(faction).size() > 1) {
            blaster.editMeta(meta -> {
                var lore = new ArrayList<>(Objects.requireNonNull(meta.lore()));
                lore.add(messages.get("class.weapon-cycle"));
                meta.lore(lore);
            });
        }
        set(BLASTER_SLOT, blaster);
        var abilities = current.abilities(faction);
        for (int key = 0; key < ABILITY_SLOTS.size(); key++) {
            info(ABILITY_SLOTS.get(key), key < abilities.size() ? loadouts.abilityCard(faction, abilities.get(key), key) : null);
        }
        info(STATS_SLOT, loadouts.statsCard(faction, current, weapon.get()));
    }

    @Override
    protected boolean isEnabled(Player player, int slot, InventoryClickEvent event) {
        return !ToolbarButton.MIDDLE.covers(slot);
    }

    @Override
    protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
        if (slot == BLASTER_SLOT) {
            cycleWeapon.accept(player);
            refresh();
            return;
        }
        int index = SLOTS.indexOf(slot);
        if (index >= 0) {
            choose.accept(player, CombatClass.values()[index]);
            refresh();
        }
    }
}

package me.blockcraft.sternenfront.menu;

import me.blockcraft.api.item.Items;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.pack.MenuTile;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.message.Messages;
import me.blockcraft.sternenfront.config.SternenfrontConfig;
import me.blockcraft.sternenfront.game.Blaster;
import me.blockcraft.sternenfront.game.CombatClass;
import me.blockcraft.sternenfront.game.Deployment;
import me.blockcraft.sternenfront.game.Faction;
import me.blockcraft.sternenfront.game.Loadouts;
import me.blockcraft.sternenfront.game.StatIcon;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The lobby's look at the four roles as the shown faction fields them, as portrait cards with the shown one framed.
 * Under them the chest's title writes what that role carries, as the deploy screen does: its blaster, both abilities
 * with their keys and its stats. The title is fixed once the chest is open, so a click on a card or on the blaster
 * opens the menu anew. A card only shows its role. The toolbar's right button makes the shown role the start class,
 * the one the round's first deploy screen marks, and says once it is; the chest's foot names the start class. A
 * player without a faction yet sees the one that would seat them now; the faction's name stands in the toolbar's
 * middle, and its tooltip says which of the two it is.
 */
public final class ClassMenu extends Menu {

    private static final int ROWS = 6;
    private static final int COLUMNS = 9;
    static final List<Integer> SLOTS = List.of(9, 14, 18, 23);
    private static final int BLASTER_SLOT = 27;
    private static final List<Integer> ABILITY_SLOTS = List.of(36, 45);
    /** An ability's row ends where the stats begin. */
    private static final int ABILITY_COLUMNS = 5;
    private static final int STATS_SLOT = ABILITY_SLOTS.getFirst() + ABILITY_COLUMNS;
    /** Where a row's two lines start, right of its well, and where the stats' column does. */
    private static final int TEXT_LEFT = 28;
    private static final int STATS_LEFT = 97;
    private static final int RIGHT = 168;
    private static final int LINE = 8;
    /** The toolbar's two lines: the faction's name in its middle, a word to a line, and the start button's label on its right. */
    private static final int FACTION_LEFT = 64;
    private static final int TOOLBAR_TOP = 20;
    private static final int START_LEFT = 116;
    private static final int START_WIDTH = 52;
    private static final int FOOT_TOP = 129;
    private static final int CHEST_WIDTH = 176;

    private final Messages messages;
    private final Component title;
    private final SternenfrontConfig config;
    private final Faction faction;
    private final CombatClass shown;
    private final CombatClass start;
    private final Blaster weapon;
    private final Consumer<Player> cycleWeapon;
    private final BiConsumer<Player, CombatClass> show;
    private final Consumer<Player> reopen;

    /** {@code show} turns the viewer to a role, and {@code makeStart} makes one the {@code start} class. */
    public ClassMenu(Messages messages, Loadouts loadouts, SternenfrontConfig config, Faction faction, boolean factionChosen,
                     CombatClass shown, CombatClass start, Blaster weapon, BiConsumer<Player, CombatClass> show,
                     BiConsumer<Player, CombatClass> makeStart, Consumer<Player> cycleWeapon, Consumer<Player> reopen) {
        super(ROWS, messages.get("class.title"));
        this.messages = messages;
        this.title = messages.get("class.title");
        this.config = config;
        this.faction = faction;
        this.shown = shown;
        this.start = start;
        this.weapon = weapon;
        this.show = show;
        this.cycleWeapon = cycleWeapon;
        this.reopen = reopen;
        closeButton(ToolbarButton.LEFT);
        var name = Placeholder.component("faction", messages.get("faction." + faction.key() + ".name").colorIfAbsent(faction.text()));
        toolbar(ToolbarButton.MIDDLE, unseen(Items.of(Material.valueOf(faction.blocks().name() + "_BANNER")).name(messages.get("class.faction", name))
                .lore(messages.getLines(factionChosen ? "class.faction-chosen" : "class.faction-likely")).hideAttributes().build()), ignored -> { });
        var role = Placeholder.component("class", messages.get(shown.messageKey(faction) + ".name"));
        toolbar(ToolbarButton.RIGHT, unseen(Items.of(Material.NAME_TAG).name(messages.get(isStart() ? "class.start.set" : "class.start.make", role))
                .lore(messages.getLines(isStart() ? "class.start.set-lore" : "class.start.make-lore", role)).build()), player -> {
            if (!isStart()) {
                makeStart.accept(player, shown);
                reopen.accept(player);
            }
        });
        var classes = CombatClass.values();
        for (int index = 0; index < classes.length; index++) {
            boolean chosen = classes[index] == shown;
            tile(SLOTS.get(index), tileOf(faction, classes[index]), MenuTile.Shape.WIDE, loadouts.roleCard(faction, classes[index], chosen,
                    List.of(messages.get(chosen ? "class.shown" : "class.show"))));
        }
        var blaster = loadouts.blaster(weapon);
        if (cyclable()) {
            blaster.editMeta(meta -> {
                var lore = new ArrayList<>(Objects.requireNonNull(meta.lore()));
                lore.add(messages.get("class.weapon-cycle"));
                meta.lore(lore);
            });
        }
        area(BLASTER_SLOT, COLUMNS, 1);
        set(BLASTER_SLOT, unseen(blaster));
        var abilities = shown.abilities(faction);
        for (int key = 0; key < ABILITY_SLOTS.size() && key < abilities.size(); key++) {
            area(ABILITY_SLOTS.get(key), ABILITY_COLUMNS, 1);
            info(ABILITY_SLOTS.get(key), unseen(loadouts.abilityCard(faction, abilities.get(key), key)));
        }
        area(STATS_SLOT, COLUMNS - ABILITY_COLUMNS, ABILITY_SLOTS.size());
        info(STATS_SLOT, unseen(loadouts.statsCard(faction, shown, weapon)));
    }

    static MenuTile tileOf(Faction faction, CombatClass combatClass) {
        return MenuTile.valueOf("STERNENFRONT_" + faction.name() + "_" + combatClass.name());
    }

    /** {@code item} for its tooltip alone, where the title draws the picture. */
    private static ItemStack unseen(ItemStack item) {
        return Items.of(item).model(MenuIcon.EMPTY_MODEL).build();
    }

    private boolean isStart() {
        return shown == start;
    }

    private boolean cyclable() {
        return shown.weapons(faction).size() > 1;
    }

    @Override
    protected Optional<Component> screen() {
        var screen = Component.text()
                .append(UiFont.menuTitle(ROWS, true, true, Component.empty()))
                .append(UiFont.overlaid(UiFont.Overlay.STERNENFRONT_CLASS, Component.empty()));
        var classes = CombatClass.values();
        for (int index = 0; index < classes.length; index++) {
            var card = new MenuTile.Placement(SLOTS.get(index), tileOf(faction, classes[index]), MenuTile.Shape.WIDE);
            screen.append(UiFont.tile(card, Component.text(plain(classes[index].messageKey(faction) + ".short"))));
            if (classes[index] == shown) {
                screen.append(UiFont.selected(card));
            }
        }
        var words = plain("faction." + faction.key() + ".name").split(" ");
        for (int index = 0; index < words.length && index < 2; index++) {
            screen.append(DeployScreen.labelAt(FACTION_LEFT, TOOLBAR_TOP + (words.length == 1 ? LINE / 2 : index * LINE), words[index],
                    faction.text().value(), START_LEFT - FACTION_LEFT));
        }
        var button = messages.getLines(isStart() ? "class.screen.start-set" : "class.screen.start-make").stream()
                .map(line -> PlainTextComponentSerializer.plainText().serialize(line)).toList();
        for (int index = 0; index < button.size() && index < 2; index++) {
            int width = DeployScreen.labelWidth(button.get(index));
            screen.append(DeployScreen.labelAt(START_LEFT + (START_WIDTH - width) / 2, TOOLBAR_TOP + index * LINE, button.get(index),
                    DeployScreen.WHITE, START_WIDTH));
        }
        String later = plain("class.screen.later", Placeholder.component("class", messages.get(start.messageKey(faction) + ".short")));
        screen.append(DeployScreen.labelAt((CHEST_WIDTH - DeployScreen.labelWidth(later)) / 2, FOOT_TOP, later, DeployScreen.WHITE, CHEST_WIDTH));
        int top = DeployScreen.y(BLASTER_SLOT);
        screen.append(DeployScreen.statAt(DeployScreen.x(BLASTER_SLOT) + 4, top + 4, StatIcon.DAMAGE));
        screen.append(DeployScreen.labelAt(TEXT_LEFT, top + 1, plain("blaster." + weapon.key() + ".name"), DeployScreen.WHITE, RIGHT - TEXT_LEFT));
        screen.append(DeployScreen.labelAt(TEXT_LEFT, top + 1 + LINE, plain(cyclable() ? "class.screen.weapon-cycle" : "class.screen.weapon"),
                cyclable() ? DeployScreen.GOLD : DeployScreen.MUTED, RIGHT - TEXT_LEFT));
        var abilities = shown.abilities(faction);
        for (int key = 0; key < ABILITY_SLOTS.size() && key < abilities.size(); key++) {
            var ability = abilities.get(key);
            int row = DeployScreen.y(ABILITY_SLOTS.get(key));
            screen.append(DeployScreen.abilityAt(DeployScreen.x(ABILITY_SLOTS.get(key)), row, ability.icon()));
            screen.append(DeployScreen.labelAt(TEXT_LEFT, row + 1, plain(ability.messageKey(faction) + ".name"), DeployScreen.WHITE,
                    STATS_LEFT - 5 - TEXT_LEFT));
            screen.append(DeployScreen.labelAt(TEXT_LEFT, row + 1 + LINE, plain("deploy.screen.ability-key",
                    Placeholder.unparsed("key", Deployment.CONTROL_KEYS.get(key))), DeployScreen.MUTED, STATS_LEFT - 5 - TEXT_LEFT));
        }
        var stats = DeployMenu.classStats(messages, config, faction, shown, weapon);
        for (int index = 0; index < stats.size() && index < ABILITY_SLOTS.size() * 2; index++) {
            var stat = stats.get(index);
            int line = DeployScreen.y(ABILITY_SLOTS.get(index / 2)) + 1 + index % 2 * LINE;
            int value = RIGHT - DeployScreen.ICON_ADVANCE - DeployScreen.labelWidth(stat.value());
            screen.append(DeployScreen.labelAt(STATS_LEFT, line, stat.label(), DeployScreen.MUTED, value - 1 - STATS_LEFT));
            screen.append(DeployScreen.labelAt(value, line, stat.value(), DeployScreen.WHITE, RIGHT - value));
            stat.icon().ifPresent(icon -> screen.append(DeployScreen.statAt(RIGHT - DeployScreen.ICON_ADVANCE + 1, line - 2, icon)));
        }
        return Optional.of(screen.append(title).build());
    }

    private String plain(String key, TagResolver... resolvers) {
        return PlainTextComponentSerializer.plainText().serialize(messages.get(key, resolvers));
    }

    @Override
    protected boolean isEnabled(Player player, int slot, InventoryClickEvent event) {
        return !ToolbarButton.MIDDLE.covers(slot);
    }

    @Override
    protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
        if (slot / COLUMNS == BLASTER_SLOT / COLUMNS) {
            if (cyclable()) {
                cycleWeapon.accept(player);
                reopen.accept(player);
            }
            return;
        }
        int index = SLOTS.indexOf(slot);
        if (index >= 0 && CombatClass.values()[index] != shown) {
            show.accept(player, CombatClass.values()[index]);
            reopen.accept(player);
        }
    }
}

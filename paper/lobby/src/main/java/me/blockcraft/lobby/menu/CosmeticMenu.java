package me.blockcraft.lobby.menu;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.MenuState;
import me.blockcraft.api.shop.Purchases;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.lobby.LobbyPermissions;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

final class CosmeticMenu<C> extends Menu {

    private static final int COLUMNS = 9;

    private final Menus menus;
    private final CosmeticKind<C> kind;
    private final Set<String> owned;
    private final boolean premium;
    private final List<Integer> slots;
    private final int removeSlot;

    CosmeticMenu(Menus menus, CosmeticKind<C> kind, Player viewer, Set<String> owned) {
        super(kind.rows(), kind.title());
        this.menus = menus;
        this.kind = kind;
        this.owned = new HashSet<>(owned);
        premium = viewer.hasPermission(LobbyPermissions.PREMIUM);
        slots = layout(kind.choices().size(), kind.rows());
        removeSlot = kind.rows() * COLUMNS - 2;
        refresh(viewer);
        backButton(kind.back());
    }

    private void refresh(Player player) {
        var messages = menus.messages(player);
        var choices = kind.choices();
        for (int index = 0; index < choices.size(); index++) {
            var choice = choices.get(index);
            boolean unlocked = owns(choice);
            boolean equipped = unlocked && equipped(player, choice);
            var lore = new ArrayList<>(kind.description().apply(choice));
            var earned = earnedItem(choice);
            var milestone = earned.flatMap(item -> BlockcraftApi.get().achievements().levelRewards().stream()
                    .filter(reward -> reward.cosmetic().filter(cosmetic -> cosmetic.item().equals(item)).isPresent())
                    .findFirst());
            if (unlocked) {
                lore.add(messages.get(equipped ? "cosmetics.equipped" : "cosmetics.owned"));
            } else if (earned.isPresent()) {
                lore.add(milestone.map(reward -> messages.get("cosmetics.level-locked", Formatter.number("level", reward.threshold())))
                        .orElseGet(() -> messages.get("cosmetics.earned-locked")));
            } else if (premiumLocked(choice)) {
                lore.add(messages.get("cosmetics.premium-locked"));
            } else {
                lore.add(kind.price().map(price -> messages.get("cosmetics.locked", Formatter.number("coins", price.coins())))
                        .orElseGet(() -> messages.get("cosmetics.earned-locked")));
            }
            if (milestone.isPresent()) {
                lore.add(messages.get("cosmetics.earned-only"));
            }
            if (!premiumLocked(choice)) {
                kind.preview().ifPresent(preview -> lore.add(messages.get(menus.settings().enabled(player, PlayerSetting.EFFECTS)
                        ? preview.loreKey() : "cosmetics.preview-disabled")));
            }
            var icon = Items.of(kind.picture().apply(choice)).name(kind.name().apply(choice)).lore(lore)
                    .state(equipped ? MenuState.ACTIVE : unlocked ? MenuState.OWNED : MenuState.LOCKED);
            if (equipped) {
                icon.glow();
            }
            set(slots.get(index), icon.build());
        }
        set(removeSlot, Items.of(Material.BUCKET).name(messages.get("cosmetics.remove"))
                .lore(messages.get(selected(player).isPresent() ? "cosmetics.remove-lore" : "cosmetics.empty-remove")).build());
    }

    private Optional<String> selected(Player player) {
        return menus.settings().get(player, kind.setting());
    }

    private boolean equipped(Player player, C choice) {
        return selected(player).filter(kind.key().apply(choice)::equals).isPresent()
                && kind.live().map(live -> live.present().test(player, choice)).orElse(true);
    }

    private boolean owns(C choice) {
        return earnedItem(choice).map(owned::contains)
                .orElseGet(() -> kind.price().map(price -> owned.contains(price.item().apply(choice))).orElse(!kind.premium() || premium));
    }

    private boolean premiumLocked(C choice) {
        return kind.premium() && !premium && earnedItem(choice).isEmpty() && kind.price().isEmpty();
    }

    private Optional<String> earnedItem(C choice) {
        return kind.unlock().flatMap(unlock -> unlock.item().apply(choice));
    }

    /**
     * Where each choice sits: row by row, each row's choices centred, the last row two slots short for the remove and
     * exit buttons.
     */
    static List<Integer> layout(int choices, int rows) {
        var slots = new ArrayList<Integer>(choices);
        for (int row = 0; row < rows && slots.size() < choices; row++) {
            int width = row == rows - 1 ? COLUMNS - 2 : COLUMNS;
            int inRow = Math.min(width, choices - slots.size());
            for (int column = 0; column < inRow; column++) {
                slots.add(row * COLUMNS + (width - inRow) / 2 + column);
            }
        }
        if (slots.size() < choices) {
            throw new IllegalArgumentException(choices + " choices do not fit in " + rows + " rows");
        }
        return List.copyOf(slots);
    }

    private Optional<C> choiceAt(int slot) {
        int index = slots.indexOf(slot);
        return index < 0 ? Optional.empty() : Optional.of(kind.choices().get(index));
    }

    private boolean previews(InventoryClickEvent event) {
        return event.isRightClick() && kind.preview().isPresent();
    }

    @Override
    protected void onSettingChanged(Player player, PlayerSetting setting) {
        if (setting == kind.setting() || setting == PlayerSetting.EFFECTS) {
            refresh(player);
        }
    }

    @Override
    protected boolean isEnabled(Player player, int slot, InventoryClickEvent event) {
        if (slot == removeSlot) {
            return selected(player).isPresent();
        }
        return choiceAt(slot).map(choice -> {
            boolean earned = earnedItem(choice).isPresent();
            if (previews(event)) {
                return menus.settings().enabled(player, PlayerSetting.EFFECTS)
                        && (earned ? owns(choice) || kind.price().isPresent() : !premiumLocked(choice));
            }
            if (earned && !owns(choice)) {
                return false;
            }
            return premiumLocked(choice) || !equipped(player, choice);
        }).orElse(true);
    }

    @Override
    protected Sounds clickSound(int slot, InventoryClickEvent event) {
        if (!previews(event) && choiceAt(slot).filter(this::premiumLocked).isPresent()) {
            return Sounds.MENU_DENY;
        }
        return slot == removeSlot || !previews(event) && choiceAt(slot).filter(this::owns).isPresent()
                ? Sounds.EQUIP : Sounds.MENU_CLICK;
    }

    @Override
    protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
        if (slot == removeSlot) {
            var cleared = menus.settings().clear(player, kind.setting());
            if (kind.setting() == PlayerSetting.WEAPON_STYLE) {
                cleared.thenAccept(saved -> {
                    if (saved && player.isOnline()) {
                        BlockcraftApi.get().notifications().feedback(player, kind.removed());
                    }
                });
            } else {
                BlockcraftApi.get().notifications().feedback(player, kind.removed());
            }
            return;
        }
        var target = choiceAt(slot);
        if (target.isEmpty()) {
            return;
        }
        var choice = target.get();
        if (previews(event)) {
            kind.preview().orElseThrow().action().show(player, choice, this::reopen);
            return;
        }
        if (owns(choice)) {
            select(player, choice);
            return;
        }
        if (earnedItem(choice).isPresent()) {
            return;
        }
        if (premiumLocked(choice)) {
            menus.openShop(player);
            return;
        }
        var price = kind.price().orElseThrow();
        String item = price.item().apply(choice);
        Purchases.confirm(player, clicked, item, price.coins(), buyer -> owned.add(item), buyer -> {
            if (owned.contains(item)) {
                select(buyer, choice);
            }
            reopen(buyer);
        });
    }

    private void reopen(Player player) {
        refresh(player);
        open(player);
    }

    private void select(Player player, C choice) {
        var live = kind.live().filter(ignored -> selected(player).filter(kind.key().apply(choice)::equals).isPresent());
        if (live.isPresent()) {
            live.get().restore().accept(player, choice);
            refresh(player);
        } else {
            var saved = menus.settings().set(player, kind.setting(), kind.key().apply(choice));
            if (kind.setting() == PlayerSetting.WEAPON_STYLE) {
                saved.thenAccept(applied -> {
                    if (applied && player.isOnline()) {
                        BlockcraftApi.get().notifications().feedback(player, kind.selected().apply(choice));
                    }
                });
                return;
            }
        }
        BlockcraftApi.get().notifications().feedback(player, kind.selected().apply(choice));
    }
}

package me.blockcraft.api.kit;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.menu.ListMenu;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.shop.Purchases;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;

public final class KitShop<K extends Enum<K> & UnlockableKit> {

    private final Messages messages;
    private final KitSelection<K> selection;
    private final KitCatalog<K> catalog;
    private final BiFunction<Messages, K, List<Component>> lore;
    private final List<K> kits;
    private final boolean cards;

    public KitShop(Messages messages, KitSelection<K> selection, KitCatalog<K> catalog, BiFunction<Messages, K, List<Component>> lore) {
        this.messages = messages;
        this.selection = selection;
        this.catalog = catalog;
        this.lore = lore;
        this.kits = catalog.kits();
        this.cards = KitCardArt.supports(kits);
    }

    public void open(Player player) {
        open(player, 0);
    }

    private void open(Player player, int page) {
        if (!selection.isOpen(player)) return;
        var api = BlockcraftApi.get();
        var id = player.getUniqueId();
        var prefix = selection.kit(player).itemPrefix();
        api.playerTasks().latest(player, () -> api.totals().of(id, List.of(), List.of(prefix)), totals -> {
            if (!selection.isOpen(player)) {
                Menu.close(player);
                return;
            }
            var view = new CatalogView(player, catalog.owned(totals.owned()), totals.coins(), page);
            view.open(player);
        });
    }

    private void select(Player player, K kit) {
        if (!selection.select(player, kit)) return;
        Sounds.EQUIP.play(player);
        var localized = PaperLanguage.messages(messages, player);
        BlockcraftApi.get().notifications().feedback(player, localized.get("kit.selected",
                Placeholder.component("kit", name(localized, kit))));
    }

    private Component name(Messages localized, K kit) {
        return localized.get("kit." + kit.key() + ".name");
    }

    private final class CatalogView {
        final Language language;
        final Messages game;
        final Messages shared;
        final Set<K> owned;
        final K selected;
        final int balance;
        final int page;

        CatalogView(Player player, Set<K> owned, int balance, int page) {
            this.language = PaperLanguage.of(player);
            this.game = messages.forLanguage(language);
            this.shared = BlockcraftApi.get().messages().forLanguage(language);
            this.owned = owned;
            this.selected = selection.kit(player);
            this.balance = balance;
            this.page = page;
        }

        void open(Player player) {
            int start = page * KitCardArt.PAGE_SIZE;
            Menu menu = cards ? new Cards(this, kits.subList(start, Math.min(start + KitCardArt.PAGE_SIZE, kits.size())))
                    : new KitMenu(this);
            menu.open(player, () -> selection.isOpen(player));
        }

        ItemStack icon(K kit, boolean status) {
            var lines = new ArrayList<>(lore.apply(game, kit));
            if (status) {
                lines.add(Component.empty());
                if (kit == selected) {
                    lines.add(game.get("menu.kits.selected"));
                } else if (owned.contains(kit)) {
                    lines.add(game.get("menu.kits.owned"));
                    lines.add(game.get("menu.kits.select"));
                } else {
                    lines.add(game.get("menu.kits.locked", Formatter.number("price", catalog.price(kit))));
                    lines.add(game.get("menu.kits.buy"));
                }
            }
            var item = Items.of(kit.icon()).name(game.get("menu.kits.entry",
                    Placeholder.component("kit", name(game, kit)))).lore(lines).hideAttributes();
            if (status && kit == selected) item.glow();
            return item.build();
        }

        void choose(Player player, K kit) {
            if (!selection.isOpen(player) || kit == selection.kit(player)) return;
            if (owned.contains(kit)) {
                select(player, kit);
                new CatalogView(player, owned, balance, page).open(player);
            } else if (cards) {
                Purchases.review(player, icon(kit, false), kit.item(), catalog.price(kit), selection::isOpen,
                        buyer -> {
                            var currentPick = selection.beginPick(buyer);
                            return () -> {
                                if (currentPick.getAsBoolean()) select(buyer, kit);
                            };
                        }, buyer -> KitShop.this.open(buyer, page),
                        (coins, buy) -> new Quote(this, kit, coins, buy).open(player));
            } else {
                Purchases.confirm(player, icon(kit, false), kit.item(), catalog.price(kit), selection::isOpen,
                        buyer -> select(buyer, kit), KitShop.this::open);
            }
        }
    }

    private final class KitMenu extends ListMenu<K> {
        private final CatalogView view;

        KitMenu(CatalogView view) {
            super(rowsFor(kits.size()), view.game.get("menu.kits.title"));
            this.view = view;
            closeButton();
            show(kits);
        }

        @Override protected ItemStack icon(K kit) { return view.icon(kit, true); }
        @Override protected boolean selectable(K kit) { return kit != view.selected; }

        @Override
        protected void onSelect(Player player, K kit, InventoryClickEvent event) {
            view.choose(player, kit);
        }
    }

    private abstract class CardMenu extends Menu {
        CardMenu(int rows, Component title) {
            super(rows, title);
        }

        void box(int slot, int columns, int rows, ItemStack item, boolean enabled) {
            area(slot, columns, rows);
            if (enabled) set(slot, item);
            else info(slot, item);
        }

        ItemStack item(Material material, Component label) {
            return Items.of(material).name(label).build();
        }

        @Override protected boolean fillEmptySlots() { return false; }
    }

    private final class Cards extends CardMenu {
        private final CatalogView view;
        private final List<K> entries;
        private final int wallet;
        private final Component screen;

        Cards(CatalogView view, List<K> entries) {
            super(KitCardArt.rows(entries.size()), view.game.get("menu.kits.title"));
            this.view = view;
            this.entries = entries;
            int rows = KitCardArt.rows(entries.size());
            this.wallet = (rows - 2) * 9 + 6;
            var layers = Component.text();
            for (int i = 0; i < entries.size(); i++) {
                var kit = entries.get(i);
                box(KitCardArt.slot(i), 3, 2, view.icon(kit, true), kit != view.selected);
                layers.append(KitCardArt.card(kit, name(view.game, kit), view.language, i, catalog.price(kit),
                        view.owned.contains(kit), kit == view.selected));
            }
            int pages = Math.ceilDiv(kits.size(), KitCardArt.PAGE_SIZE);
            var count = view.shared.get("compact-kits.count", Formatter.number("count", kits.size()));
            box(wallet, 2, 1, item(Material.GOLD_INGOT, view.shared.get("purchase.confirm-balance",
                    Formatter.number("coins", view.balance))), false);
            box(wallet + 2, 1, 1, item(Material.BARRIER, view.shared.get("menu.close")), true);
            if (pages == 1) {
                box(wallet + 9, 3, 1, item(Material.BOOK, count), false);
            } else {
                box(wallet + 9, 1, 1, item(Material.ARROW, view.shared.get("menu.previous")), view.page > 0);
                box(wallet + 10, 1, 1, item(Material.PAPER, view.shared.get("menu.page",
                        Formatter.number("page", view.page + 1), Formatter.number("pages", pages))), false);
                box(wallet + 11, 1, 1, item(Material.ARROW, view.shared.get("menu.next")), view.page + 1 < pages);
            }
            layers.append(KitCardArt.controls(rows, view.page, pages, view.balance, view.language, count));
            this.screen = KitCardArt.browse(entries.getFirst(), view.language, rows, layers.build());
        }

        @Override protected Optional<Component> screen() { return Optional.of(screen); }

        @Override
        protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
            if (slot == wallet + 2 || !selection.isOpen(player)) {
                Menu.close(player);
            } else if (slot == wallet + 9 || slot == wallet + 11) {
                KitShop.this.open(player, view.page + (slot == wallet + 9 ? -1 : 1));
            } else {
                view.choose(player, entries.get(slot / 18 * 3 + slot % 9 / 3));
            }
        }
    }

    private final class Quote extends CardMenu {
        private final CatalogView view;
        private final Runnable buy;
        private final Component screen;
        private boolean handled;

        Quote(CatalogView view, K kit, int balance, Runnable buy) {
            super(6, view.shared.get("compact-kits.confirm-title", Placeholder.component("kit", name(view.game, kit))));
            this.view = view;
            this.buy = buy;
            int price = catalog.price(kit);
            var priceLine = view.shared.get("purchase.confirm-price", Formatter.number("coins", price));
            var wallet = view.shared.get("purchase.confirm-balance", Formatter.number("coins", balance));
            boolean affordable = balance >= price;
            var remainder = view.shared.get(affordable ? "purchase.confirm-remaining" : "purchase.confirm-missing",
                    Formatter.number("coins", Math.abs((long) balance - price)));
            var lines = new ArrayList<>(lore.apply(view.game, kit));
            lines.addAll(List.of(Component.empty(), priceLine, wallet, remainder));
            box(0, 9, 4, Items.of(kit.icon()).name(name(view.game, kit)).lore(lines).hideAttributes().build(), false);
            box(36, 4, 1, item(Material.RED_DYE, view.shared.get("menu.cancel")), true);
            box(41, 4, 1, Items.of(affordable ? Material.LIME_DYE : Material.GRAY_DYE)
                    .name(view.shared.get(affordable ? "compact-kits.buy" : "compact-kits.art.blocked"))
                    .lore(List.of(priceLine, remainder)).build(), affordable);
            box(49, 4, 1, item(Material.GOLD_INGOT, wallet), false);
            this.screen = KitCardArt.quote(kit, name(view.game, kit), view.language, price, balance);
        }

        @Override
        public void open(Player player) {
            if (handled) {
                Menu.close(player);
            } else {
                super.open(player, () -> selection.isOpen(player));
            }
        }

        @Override protected Optional<Component> screen() { return Optional.of(screen); }

        @Override
        protected boolean automaticClickSound(int slot, InventoryClickEvent event) {
            return slot != 41 && !handled;
        }

        @Override
        protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
            if (handled) return;
            if (!selection.isOpen(player)) {
                Menu.close(player);
            } else if (slot == 36) {
                handled = true;
                KitShop.this.open(player, view.page);
            } else if (slot == 41) {
                handled = true;
                var pending = item(Material.CLOCK, view.shared.get("purchase.pending"));
                info(36, pending);
                info(41, pending);
                buy.run();
            }
        }
    }
}

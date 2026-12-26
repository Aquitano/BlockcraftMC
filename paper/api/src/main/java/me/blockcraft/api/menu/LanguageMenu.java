package me.blockcraft.api.menu;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class LanguageMenu extends Menu {

    private static final int GERMAN = 1;
    private static final int ENGLISH = 10;
    private static final int BACK = 20;
    private static final int BACK_OFFSET = 36;
    private static final int BACK_WIDTH = 88;
    private static final Key SCREEN = Key.key("blockcraft", "language");
    private static final Key TITLE = Key.key("blockcraft", "navigator/title");

    private final Language active;
    private final Messages messages;
    private final Optional<Consumer<Player>> back;
    private final boolean showBack;
    private CompletableFuture<Boolean> selection;

    private LanguageMenu(Language active, Messages messages, Optional<Consumer<Player>> back, boolean showBack) {
        super(showBack ? 3 : 2, messages.get("language.title"));
        this.active = active;
        this.messages = messages;
        this.back = back;
        this.showBack = showBack;
        row(GERMAN, Language.GERMAN, Material.YELLOW_BANNER);
        row(ENGLISH, Language.ENGLISH, Material.BLUE_BANNER);
        if (showBack) {
            area(BACK, 5, 1);
            set(BACK, Items.of(Material.ARROW).name(messages.get("menu.back")).build());
        }
    }

    private void row(int slot, Language language, Material icon) {
        area(slot, 7, 1);
        set(slot, Items.of(icon).name(messages.get("language." + language.key() + (language == active ? "-active" : ""))).build());
    }

    public static LiteralCommandNode<CommandSourceStack> command() {
        return Commands.literal("language")
                .requires(source -> source.getSender() instanceof Player)
                .executes(context -> {
                    open(context.getSource().getPlayerOrThrow(), Optional.empty());
                    return Command.SINGLE_SUCCESS;
                }).build();
    }

    public static void open(Player viewer, Optional<Consumer<Player>> back) {
        var active = PaperLanguage.of(viewer);
        new LanguageMenu(active, BlockcraftApi.get().messages().forLanguage(active), back, true).open(viewer);
    }

    static LanguageMenu firstJoin(Player viewer, Consumer<Player> welcome) {
        var active = PaperLanguage.of(viewer);
        return new LanguageMenu(active, BlockcraftApi.get().messages().forLanguage(active), Optional.of(welcome), false);
    }

    void afterPendingChoice(Consumer<Boolean> action) {
        if (selection == null) action.accept(false);
        else selection.thenAccept(action);
    }

    @Override
    protected boolean fillEmptySlots() {
        return false;
    }

    @Override
    protected Optional<Component> screen() {
        var plain = PlainTextComponentSerializer.plainText().serialize(messages.get("language.plaque"));
        var label = UiFont.capitals(plain, UiFont.LABEL_LETTERS);
        int width = UiFont.width(Component.text(label)) + label.length();
        var title = UiFont.space((176 - width) / 2 - 8)
                .append(Component.text(label, TextColor.color(0xffedc4)).font(TITLE));
        if (showBack) {
            var button = UiFont.space(BACK_OFFSET)
                    .append(Component.text(active == Language.GERMAN ? '\ue004' : '\ue005', NamedTextColor.WHITE).font(SCREEN))
                    .append(UiFont.space(-BACK_OFFSET - BACK_WIDTH - 1));
            title = UiFont.overlaid(SCREEN, '\ue003', button.append(title));
        }
        return Optional.of(UiFont.overlaid(SCREEN, active == Language.GERMAN ? '\ue001' : '\ue002', title));
    }

    @Override
    protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
        if (selection != null) return;
        if (slot == BACK && showBack) {
            back.orElse(Menu::close).accept(player);
            return;
        }
        if (slot != GERMAN && slot != ENGLISH) {
            return;
        }
        var api = BlockcraftApi.get();
        var choice = slot == GERMAN ? Language.GERMAN : Language.ENGLISH;
        selection = api.settings().setLanguage(player, choice);
        selection.thenAccept(saved -> {
            if (!saved) selection = null;
            if (!player.isOnline() || player.getOpenInventory().getTopInventory().getHolder(false) != this) {
                return;
            }
            if (!saved) {
                player.sendMessage(PaperLanguage.messages(api.messages(), player).get("settings.failed"));
            } else {
                back.orElse(viewer -> open(viewer, Optional.empty())).accept(player);
            }
        });
    }
}

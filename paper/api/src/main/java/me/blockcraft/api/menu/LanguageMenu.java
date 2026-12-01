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
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;
import java.util.function.Consumer;

public final class LanguageMenu extends Menu {

    private static final int GERMAN = 1;
    private static final int ENGLISH = 10;
    private static final Key SCREEN = Key.key("blockcraft", "language");
    private static final Key TITLE = Key.key("blockcraft", "navigator/title");

    private final Language active;
    private final Messages messages;
    private final Optional<Consumer<Player>> back;

    private LanguageMenu(Language active, Messages messages, Optional<Consumer<Player>> back) {
        super(2, messages.get("language.title"));
        this.active = active;
        this.messages = messages;
        this.back = back;
        row(GERMAN, Language.GERMAN, Material.YELLOW_BANNER);
        row(ENGLISH, Language.ENGLISH, Material.BLUE_BANNER);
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
        new LanguageMenu(active, BlockcraftApi.get().messages().forLanguage(active), back).open(viewer);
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
        return Optional.of(UiFont.overlaid(SCREEN, active == Language.GERMAN ? '\ue001' : '\ue002', title));
    }

    @Override
    protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
        if (slot != GERMAN && slot != ENGLISH) {
            return;
        }
        var api = BlockcraftApi.get();
        var choice = slot == GERMAN ? Language.GERMAN : Language.ENGLISH;
        api.settings().setLanguage(player, choice).thenAccept(saved -> {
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

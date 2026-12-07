package me.blockcraft.api.menu;

import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.text.NumberFormat;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

abstract class ProfileScreen extends Menu {

    static final int PAPER = 0x403b36;
    static final int CREAM = 0xffedc4;
    private static final Key SCREEN = Key.key("blockcraft", "profile/screen");
    private static final Key PLAQUE = Key.key("blockcraft", "navigator/title");

    final Messages messages;
    final TextComponent.Builder labels = Component.text();
    final NumberFormat numbers;
    private final NumberFormat compactNumbers;
    private final char background;
    private final String heading;
    private final Map<Integer, Consumer<Player>> actions = new HashMap<>();

    ProfileScreen(Messages messages, Language language, String title, String heading, char background) {
        super(6, messages.get(title));
        this.messages = messages;
        this.heading = UiFont.capitals(plain(messages.get(heading)), UiFont.LABEL_LETTERS);
        this.background = background;
        numbers = NumberFormat.getNumberInstance(language.locale());
        compactNumbers = NumberFormat.getCompactNumberInstance(language.locale(), NumberFormat.Style.SHORT);
    }

    static String plain(Component component) {
        return UiFont.titleLabel(component);
    }

    static int width(String value) {
        return UiFont.width(Component.text(value));
    }

    static String fit(String value, int pixels) {
        return UiFont.fit(value, pixels);
    }

    String number(Number value, int pixels) {
        var exact = numbers.format(value);
        return width(exact) <= pixels ? exact : fit(compactNumbers.format(value).replace('\u00a0', ' '), pixels);
    }

    void line(int x, int y, String value, int ink) {
        var text = Component.text(value, TextColor.color(ink)).font(Key.key("blockcraft", "profile/line_" + y));
        labels.append(UiFont.space(x - 8)).append(text).append(UiFont.space(8 - x - width(value)));
    }

    void sprite(int x, char glyph, int pixels) {
        labels.append(UiFont.space(x - 8)).append(Component.text(glyph, NamedTextColor.WHITE).font(SCREEN))
                .append(UiFont.space(8 - x - pixels - 1));
    }

    void control(int slot, int columns, ItemStack item, Consumer<Player> action) {
        area(slot, columns, 1);
        shortcut(slot, item, action);
    }

    void shortcut(int slot, ItemStack item, Consumer<Player> action) {
        set(slot, item);
        actions.put(slot, action);
    }

    @Override
    protected final void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
        var action = actions.get(slot);
        if (action != null) action.accept(player);
    }

    @Override
    protected final Optional<Component> screen() {
        int width = width(heading) + heading.length();
        var plaque = UiFont.space(88 - width / 2 - 8)
                .append(Component.text(heading, TextColor.color(CREAM)).font(PLAQUE));
        return Optional.of(UiFont.overlaid(SCREEN, background, labels.build().append(plaque)));
    }

    @Override
    protected final boolean fillEmptySlots() {
        return false;
    }
}

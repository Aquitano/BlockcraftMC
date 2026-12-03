package me.blockcraft.api.shop;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.chat.ChatPrompt;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.sound.Sounds;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

/** Quotes a coin unlock and returns to the buying menu after the transaction. */
public final class Purchases {

    @FunctionalInterface
    public interface Confirmation {
        void show(int balance, Runnable buy);
    }

    private record Quote(int balance, boolean owned) { }

    private final BlockcraftApi api;
    private final ItemStack subject;
    private final String item;
    private final int price;
    private final Predicate<Player> eligible;
    private final Function<Player, Runnable> onConfirmation;
    private final Consumer<Player> returnTo;
    private boolean submitted;

    private Purchases(ItemStack subject, String item, int price, Predicate<Player> eligible,
                      Function<Player, Runnable> onConfirmation, Consumer<Player> returnTo) {
        this.api = BlockcraftApi.get();
        this.subject = subject.clone();
        this.item = item;
        this.price = price;
        this.eligible = eligible;
        this.onConfirmation = onConfirmation;
        this.returnTo = returnTo;
    }

    public static void confirm(Player player, ItemStack subject, String item, int price,
                               Consumer<Player> onOwned, Consumer<Player> returnTo) {
        confirm(player, subject, item, price, ignored -> true, onOwned, returnTo);
    }

    /** {@code eligible} is a pure check, such as whether the game is still in its lobby. */
    public static void confirm(Player player, ItemStack subject, String item, int price, Predicate<Player> eligible,
                               Consumer<Player> onOwned, Consumer<Player> returnTo) {
        var purchase = new Purchases(subject, item, price, eligible, buyer -> () -> onOwned.accept(buyer), returnTo);
        purchase.quote(player, balance -> purchase.askInChat(player, balance));
    }

    /** A menu can present the same authoritative quote, including an unaffordable one. */
    public static void review(Player player, ItemStack subject, String item, int price, Predicate<Player> eligible,
                              Function<Player, Runnable> onConfirmation, Consumer<Player> returnTo, Confirmation confirmation) {
        var purchase = new Purchases(subject, item, price, eligible, onConfirmation, returnTo);
        purchase.quote(player, balance -> confirmation.show(balance, () -> purchase.buy(player)));
    }

    private void quote(Player player, IntConsumer confirm) {
        if (!available(player)) {
            return;
        }
        var id = player.getUniqueId();
        api.playerTasks().latest(player, () -> {
            var totals = api.totals().of(id, List.of(), List.of(item));
            return new Quote(totals.coins(), totals.owned().contains(item));
        }, quote -> {
            if (!available(player)) {
                Menu.close(player);
                return;
            }
            if (quote.owned()) {
                var current = api.playerTasks().currentScreen(player);
                onConfirmation.apply(player).run();
                returnIfCurrent(player, current);
                return;
            }
            confirm.accept(quote.balance());
        });
    }

    private void askInChat(Player player, int balance) {
        if (balance < price) {
            Sounds.MENU_DENY.play(player);
            api.notifications().feedback(player, PaperLanguage.messages(api.messages(), player).get("purchase.confirm-missing",
                    Formatter.number("coins", (long) price - balance)));
            return;
        }
        Menu.close(player, closed -> closed.sendMessage(prompt(closed, balance)));
    }

    private Component prompt(Player player, int balance) {
        var messages = PaperLanguage.messages(api.messages(), player);
        var details = Component.join(JoinConfiguration.newlines(),
                messages.get("purchase.confirm-price", Formatter.number("coins", price)),
                messages.get("purchase.confirm-balance", Formatter.number("coins", balance)),
                messages.get("purchase.confirm-remaining", Formatter.number("coins", balance - price)));
        var prompt = new ChatPrompt(player);
        return messages.get("purchase.prompt",
                Placeholder.component("item", subjectName()),
                Formatter.number("coins", price),
                Placeholder.component("buy", prompt.button(messages.get("purchase.buy"), details, this::buy)),
                Placeholder.component("cancel", prompt.button(messages.get("purchase.cancel"),
                        messages.get("purchase.cancel-hover"), cancelled -> {
                            if (eligible.test(cancelled)) {
                                returnTo.accept(cancelled);
                            }
                        })));
    }

    private void buy(Player player) {
        if (submitted || !available(player)) {
            return;
        }
        submitted = true;
        var whenOwned = onConfirmation.apply(player);
        var messages = PaperLanguage.messages(api.messages(), player);
        api.notifications().feedback(player, messages.get("purchase.pending"));
        var current = api.playerTasks().currentScreen(player);
        var id = player.getUniqueId();
        var name = api.realName(player);
        api.playerTasks().write(player, () -> api.shop().buy(id, name, item, price), purchase -> {
            switch (purchase.outcome()) {
                case BOUGHT -> {
                    api.notifications().rewardSound(player, Sounds.PURCHASE);
                    api.notifications().feedback(player, messages.get("purchase.completed"));
                    player.sendMessage(messages.get("purchase.bought",
                            Placeholder.component("item", subjectName()), Formatter.number("coins", price)));
                    whenOwned.run();
                }
                case ALREADY_OWNED -> {
                    api.notifications().feedback(player, messages.get("purchase.completed"));
                    whenOwned.run();
                }
                case NOT_ENOUGH_COINS -> {
                    Sounds.MENU_DENY.play(player);
                    api.notifications().feedback(player, messages.get("purchase.confirm-missing",
                            Formatter.number("coins", (long) price - purchase.balance())));
                    player.sendMessage(messages.get("purchase.too-expensive", Formatter.number("coins", price)));
                }
            }
            player.sendMessage(messages.get("purchase.balance", Formatter.number("coins", purchase.balance())));
            returnIfCurrent(player, current);
        }, failed -> {
            api.notifications().feedback(failed, messages.get("operation.failed"));
            returnIfCurrent(failed, current);
        });
    }

    private Component subjectName() {
        var meta = subject.getItemMeta();
        var name = meta == null ? null : meta.displayName();
        return name != null ? name : Component.translatable(subject.translationKey());
    }

    private boolean available(Player player) {
        if (eligible.test(player)) {
            return true;
        }
        Sounds.MENU_DENY.play(player);
        api.notifications().feedback(player, PaperLanguage.messages(api.messages(), player).get("purchase.unavailable"));
        return false;
    }

    private void returnIfCurrent(Player player, BooleanSupplier current) {
        if (current.getAsBoolean() && eligible.test(player)) {
            returnTo.accept(player);
        }
    }
}

package me.blockcraft.duell.game;

import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

final class Rematch {

    private static final ClickCallback.Options BUTTON = ClickCallback.Options.builder()
            .uses(ClickCallback.UNLIMITED_USES)
            .lifetime(Duration.ofMinutes(1))
            .build();

    enum Answer { ASKED, WAITING, AGREED, SETTLED }

    /** Who asked when; the second request within the window of the first settles it, for good. */
    static final class Requests {

        private final Duration window;
        private final Map<UUID, Instant> asked = new HashMap<>();
        private boolean settled;

        Requests(Duration window) {
            this.window = window;
        }

        Answer ask(UUID player, UUID opponent, Instant now) {
            if (settled) {
                return Answer.SETTLED;
            }
            if (pending(opponent, now)) {
                settled = true;
                return Answer.AGREED;
            }
            if (pending(player, now)) {
                return Answer.WAITING;
            }
            asked.put(player, now);
            return Answer.ASKED;
        }

        boolean awaiting(Instant now) {
            return !settled && asked.keySet().stream().anyMatch(player -> pending(player, now));
        }

        private boolean pending(UUID player, Instant now) {
            var at = asked.get(player);
            return at != null && !now.isAfter(at.plus(window));
        }
    }

    private final Plugin plugin;
    private final Messages messages;
    private final Requests requests;
    private final String identity = UUID.randomUUID().toString();
    private final BiPredicate<Player, Player> valid;
    private final BiConsumer<Player, Player> agreed;
    private final Map<UUID, UUID> opponents = new HashMap<>();
    private boolean starting;

    Rematch(Plugin plugin, Messages messages, Duration window, BiPredicate<Player, Player> valid,
            BiConsumer<Player, Player> agreed) {
        this.plugin = plugin;
        this.messages = messages;
        this.requests = new Requests(window);
        this.valid = valid;
        this.agreed = agreed;
    }

    void offer(Player player, Player opponent) {
        var opponentId = opponent.getUniqueId();
        opponents.put(player.getUniqueId(), opponentId);
        player.sendMessage(button("rematch.offer", player, opponent.getName(), clicker -> ask(clicker, opponentId)));
    }

    String identity() {
        return identity;
    }

    boolean awaiting() {
        return starting || requests.awaiting(Instant.now());
    }

    void request(Player player, String itemIdentity) {
        if (identity.equals(itemIdentity)) {
            request(player);
        }
    }

    void request(Player player) {
        var opponent = opponents.get(player.getUniqueId());
        if (opponent != null) {
            ask(player, opponent);
        }
    }

    private void ask(Player player, UUID opponentId) {
        var opponent = Bukkit.getPlayer(opponentId);
        if (opponent == null || !valid.test(player, opponent)) {
            player.sendMessage(PaperLanguage.messages(messages, player).get("rematch.gone"));
            Sounds.MENU_DENY.play(player);
            return;
        }
        var opponentName = Placeholder.unparsed("opponent", opponent.getName());
        switch (requests.ask(player.getUniqueId(), opponentId, Instant.now())) {
            case ASKED -> {
                player.sendMessage(PaperLanguage.messages(messages, player).pick("rematch.asked", opponentName));
                var playerId = player.getUniqueId();
                opponent.sendMessage(PaperLanguage.messages(messages, opponent).get("rematch.request", Placeholder.unparsed("player", player.getName()))
                        .append(button("rematch.accept", opponent, player.getName(), clicker -> ask(clicker, playerId))));
                Sounds.NOTIFY.play(opponent);
            }
            case WAITING -> player.sendMessage(PaperLanguage.messages(messages, player).get("rematch.waiting", opponentName));
            case AGREED -> {
                starting = true;
                Tasks.sync(plugin, () -> {
                    starting = false;
                    if (valid.test(player, opponent)) {
                        agreed.accept(player, opponent);
                    }
                });
            }
            case SETTLED -> {
            }
        }
    }

    private Component button(String key, Player recipient, String opponent, Consumer<Player> action) {
        var messages = PaperLanguage.messages(this.messages, recipient);
        var name = Placeholder.unparsed("opponent", opponent);
        return messages.get(key, name)
                .hoverEvent(HoverEvent.showText(messages.get(key + "-hover", name)))
                .clickEvent(ClickEvent.callback(audience -> {
                    if (audience instanceof Player player && player.getUniqueId().equals(recipient.getUniqueId())) {
                        Sounds.MENU_CLICK.play(player);
                        Tasks.sync(plugin, () -> action.accept(player));
                    }
                }, BUTTON));
    }
}

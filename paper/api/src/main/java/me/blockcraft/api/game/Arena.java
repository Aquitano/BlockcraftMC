package me.blockcraft.api.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.player.Arrival;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;

/**
 * What every game says at the moments they share, from BlockcraftAPI's {@code arena} texts but under the game's
 * own prefix: the arrival card, who joined and left the round, who dropped out and may come back, whom a spectator
 * came for or picked to watch, the tag on spectator chat, the countdowns that {@link LobbyCountdown} and {@link ServerRestart} run, and the trackers and
 * last minutes of a {@link Round}.
 */
public final class Arena {

    private final Messages gameMessages;
    private final Messages messages;
    private final Sounds arrivalSound;

    /** {@code gameMessages} is the game's own file; it names the game as {@code game-name}. */
    public Arena(Messages gameMessages, Sounds arrivalSound) {
        this.arrivalSound = arrivalSound;
        this.gameMessages = gameMessages;
        this.messages = BlockcraftApi.get().messages().prefixedLike(gameMessages);
    }

    public void arrive(Player player) {
        Arrival.show(player, gameMessages.clientSelected("game-name", " / "), arrivalSound);
    }

    public void welcome(Player player, int online, int max) {
        arrive(player);
        player.sendMessage(PaperLanguage.messages(gameMessages, player).get("join.introduction"));
        broadcast("arena.joined", player, online, max);
    }

    /** A spectator who came for a friend: put next to them and told whose round they are watching. */
    public void follow(Player spectator, Player friend) {
        spectator.teleport(friend);
        spectator.sendMessage(PaperLanguage.messages(messages, spectator).get("arena.spectating", Placeholder.unparsed("player", friend.getName())));
    }

    /** A spectator's own pick, told in the action bar, so that stepping through the players does not fill the chat. */
    void jump(Player spectator, Player target) {
        spectator.teleport(target);
        BlockcraftApi.get().notifications().feedback(spectator,
                PaperLanguage.messages(messages, spectator).get("arena.watching", Placeholder.unparsed("player", target.getName())));
    }

    /** Told to whoever joined a round already running, with the buttons to pick a player and to leave. */
    void offerSpectating(Player spectator, String key, Component pick, Component lobby) {
        spectator.sendMessage(PaperLanguage.messages(messages, spectator).get(key, Placeholder.component("pick", pick),
                Placeholder.component("lobby", lobby)));
    }

    Component spectatorChatTag() {
        return messages.get("arena.spectator-chat");
    }

    public void farewell(Player player, int online, int max) {
        broadcast("arena.left", player, online, max);
    }

    void steppedOut(Player player, int seconds) {
        broadcast("arena.stepped-out", Placeholder.unparsed("player", player.getName()),
                Formatter.number("seconds", seconds));
    }

    void back(Player player) {
        broadcast("arena.back", Placeholder.unparsed("player", player.getName()));
    }

    void gaveUp(String player) {
        broadcast("arena.gave-up", Placeholder.unparsed("player", player));
    }

    /** One of the round's own answers to {@code player}, such as the outcome of /start. */
    void tell(Player player, String key) {
        player.sendMessage(PaperLanguage.messages(messages, player).get(key));
    }

    void announceStarted() {
        broadcast("arena.started");
    }

    void announceCancelled() {
        broadcast("arena.cancelled");
    }

    void announceStart(int seconds) {
        broadcast("arena.starting-in", Formatter.number("seconds", seconds), Formatter.choice("unit", seconds));
    }

    void announceRestart(int seconds) {
        broadcast("arena.restart-in", Formatter.number("seconds", seconds), Formatter.choice("unit", seconds));
    }

    void announceSaving() {
        broadcast("arena.saving");
    }

    void announceNextRound(int seconds) {
        broadcast("arena.next-round-in", Formatter.number("seconds", seconds));
    }

    void announceTrackers(int minutes) {
        var time = Formatter.number("minutes", minutes);
        int lines = messages.getLines("arena.tracker", time).size();
        for (int line = 0; line < lines; line++) {
            int index = line;
            PaperLanguage.broadcast(language -> {
                var rendered = messages.forLanguage(language).getLines("arena.tracker", time);
                return index < rendered.size() ? rendered.get(index) : Component.empty();
            });
        }
    }

    void announceEnd(int minutes) {
        broadcast(minutes == 1 ? "arena.ends-in-minute" : "arena.ends-in-minutes",
                Formatter.number("minutes", minutes));
    }

    private void broadcast(String key, TagResolver... tags) {
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get(key, tags));
    }

    private void broadcast(String key, Player player, int online, int max) {
        broadcast(key,
                Placeholder.unparsed("player", player.getName()),
                Formatter.number("online", online),
                Formatter.number("max", max));
    }
}

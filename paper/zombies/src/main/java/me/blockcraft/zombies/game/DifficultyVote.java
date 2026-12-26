package me.blockcraft.zombies.game;

import me.blockcraft.api.game.Ballot;
import me.blockcraft.api.game.LobbyHotbar;
import me.blockcraft.api.game.VoteMenu;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.BooleanSupplier;

/** The lobby's vote on the run's difficulty, decided at the start; a lobby that nobody votes in plays it normal. */
final class DifficultyVote {

    private final Messages messages;
    private final Ballot<Difficulty> ballot = new Ballot<>();
    private final Random random = new Random();
    private Optional<Difficulty> decided = Optional.empty();

    DifficultyVote(Messages messages) {
        this.messages = messages;
    }

    LobbyHotbar.Choice hotbarChoice(BooleanSupplier lobby) {
        return new LobbyHotbar.Choice(MenuIcon.VOTE, viewer -> PaperLanguage.messages(messages, viewer).get("difficulty.item"), () -> lobby.getAsBoolean() && decided.isEmpty(), this::show);
    }

    void withdraw(Player player) {
        ballot.withdraw(player.getUniqueId());
    }

    Difficulty decide() {
        if (decided.isEmpty()) {
            var all = List.of(Difficulty.values());
            boolean voted = all.stream().anyMatch(difficulty -> ballot.votes(Optional.of(difficulty)) > 0);
            decided = Optional.of(voted ? ballot.winner(all, random).orElseThrow() : Difficulty.NORMAL);
        }
        return decided.orElseThrow();
    }

    private void show(Player player) {
        if (decided.isPresent()) {
            VoteMenu.closed(player, messages);
            return;
        }
        var localized = PaperLanguage.messages(messages, player);
        var options = Arrays.stream(Difficulty.values()).map(difficulty -> new VoteMenu.Option(Optional.of(difficulty.key()),
                localized.get("difficulty." + difficulty.key() + ".name"), ItemStack.of(difficulty.icon()),
                localized.getLines("difficulty." + difficulty.key() + ".lore"), ballot.votes(Optional.of(difficulty)))).toList();
        var own = ballot.choiceOf(player.getUniqueId()).map(choice -> choice.map(Difficulty::key));
        new VoteMenu(player, localized.get("difficulty.title"), options, Optional.empty(), own, Optional.empty(), this::vote).open(player);
    }

    private void vote(Player player, Optional<String> key) {
        Menu.close(player);
        var difficulty = key.flatMap(chosen -> Arrays.stream(Difficulty.values()).filter(each -> each.key().equals(chosen)).findFirst());
        if (decided.isPresent() || difficulty.isEmpty()) {
            VoteMenu.closed(player, messages);
            return;
        }
        boolean changed = ballot.cast(player.getUniqueId(), difficulty).isPresent();
        VoteMenu.confirm(player, messages, PaperLanguage.messages(messages, player).get("difficulty." + difficulty.get().key() + ".name"), changed);
    }
}

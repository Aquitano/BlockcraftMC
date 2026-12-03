package me.blockcraft.cores.menu;

import me.blockcraft.api.game.Round;
import me.blockcraft.api.menu.TeamRoster;
import me.blockcraft.common.message.Messages;
import me.blockcraft.cores.game.Side;
import me.blockcraft.cores.game.Teams;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.function.BiConsumer;

public final class TeamMenu {
    private TeamMenu() {}

    public static TeamRoster<Side> create(Round round, Messages catalog, Teams teams, int capacity, BiConsumer<Player, Side> join) {
        return new TeamRoster<>(round, catalog, messages -> Arrays.stream(Side.values()).map(side ->
                new TeamRoster.Entry<>(side, side.displayName(messages), side.wool(),
                        side == Side.RED ? TeamRoster.Crest.RED : TeamRoster.Crest.LIGHT_BLUE, teams.members(side), capacity)).toList(), join);
    }
}

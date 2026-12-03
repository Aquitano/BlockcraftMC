package me.blockcraft.sternenfront.menu;

import me.blockcraft.api.game.Round;
import me.blockcraft.api.menu.TeamRoster;
import me.blockcraft.common.message.Messages;
import me.blockcraft.sternenfront.game.Faction;
import me.blockcraft.sternenfront.game.Teams;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.function.BiConsumer;

public final class TeamMenu {
    private TeamMenu() {}

    public static TeamRoster<Faction> create(Round round, Messages catalog, Teams teams, int capacity, BiConsumer<Player, Faction> join) {
        return new TeamRoster<>(round, catalog, messages -> Arrays.stream(Faction.values()).map(faction -> {
            var name = messages.get("faction." + faction.key() + ".name").colorIfAbsent(faction.text());
            boolean republic = faction == Faction.KOLONIEN;
            return new TeamRoster.Entry<>(faction, name, republic ? messages.get("faction.kolonien.short-name") : name,
                    Material.valueOf(faction.blocks().name() + "_BANNER"), republic ? TeamRoster.Crest.REPUBLIC : TeamRoster.Crest.SEPARATISTS,
                    teams.members(faction), capacity);
        }).toList(), join);
    }
}

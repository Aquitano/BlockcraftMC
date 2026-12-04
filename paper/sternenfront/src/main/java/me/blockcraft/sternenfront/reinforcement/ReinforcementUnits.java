package me.blockcraft.sternenfront.reinforcement;

import me.blockcraft.api.pack.MenuState;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.sternenfront.game.Faction;
import me.blockcraft.sternenfront.game.Loadouts;
import me.blockcraft.sternenfront.hero.BattlePoints;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Optional;

public final class ReinforcementUnits {

    private final ReinforcementConfig config;
    private final ReinforcementRoster roster;
    private final BattlePoints points;
    private final Messages messages;
    private final Loadouts loadouts;

    public ReinforcementUnits(ReinforcementConfig config, BattlePoints points, Messages messages, Loadouts loadouts) {
        this.config = config;
        this.roster = new ReinforcementRoster(config, points);
        this.points = points;
        this.messages = messages;
        this.loadouts = loadouts;
    }

    public ReinforcementRoster roster() {
        return roster;
    }

    public Component name(Reinforcement unit) {
        return name(unit, messages);
    }

    public Component name(Reinforcement unit, Messages messages) {
        return messages.get("reinforcement." + unit.key() + ".name");
    }

    public int cost(Reinforcement unit) {
        return config.stats(unit).cost();
    }

    public ReinforcementConfig.Stats stats(Reinforcement unit) {
        return config.stats(unit);
    }

    public void equip(Player player, Reinforcement unit) {
        player.getInventory().clear();
        player.getInventory().setItem(0, loadouts.forViewer(player).blaster(unit.blaster()));
        loadouts.dress(player, unit.faction(), Optional.of(unit.helmet()));
        player.getInventory().setHelmet(unit.helmet().item().name(name(unit, PaperLanguage.messages(messages, player))).build());
        var stats = config.stats(unit);
        Loadouts.fit(player, stats.speed(), 1);
        loadouts.health(player, stats.health());
        unit.abilities().forEach(ability -> player.setCooldown(ability.material(), 0));
    }

    public ItemStack card(Player viewer, Faction faction, Reinforcement unit, boolean picked, boolean confirmed) {
        var messages = PaperLanguage.messages(this.messages, viewer);
        var stats = config.stats(unit);
        var lore = new ArrayList<Component>();
        lore.add(messages.get("reinforcement.cost", Formatter.number("cost", stats.cost()),
                Formatter.number("points", points.of(viewer.getUniqueId())), Formatter.number("active", roster.count(unit)),
                Formatter.number("limit", stats.limit())));
        boolean affordable = roster.affordable(viewer.getUniqueId(), faction, unit);
        var action = messages.get(!roster.open(faction, unit) ? "reinforcement.taken" : !affordable ? "reinforcement.too-few-points"
                : picked ? confirmed ? "deploy.queued" : "reinforcement.picked" : "reinforcement.pick");
        lore.add(faction == Faction.KOLONIEN ? action.append(messages.get("reinforcement.cycle")) : action);
        var card = unit.blaster().model().item().name(name(unit, messages)).lore(lore).hideAttributes();
        if (!affordable) {
            card.state(MenuState.LOCKED);
        }
        if (picked && affordable) {
            card.glow();
        }
        return card.build();
    }
}

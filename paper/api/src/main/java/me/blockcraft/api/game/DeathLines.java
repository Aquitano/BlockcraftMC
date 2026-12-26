package me.blockcraft.api.game;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

/** The line a round announces a death with: what killed the player, and who, when a recent hit credits someone. */
public final class DeathLines {

    public record Death(Optional<Player> killer, Function<Language, Component> line) {
        public void broadcast() {
            PaperLanguage.broadcast(line);
        }
    }

    private final Messages messages;

    DeathLines(Messages messages) {
        this.messages = messages;
    }

    Death resolve(PlayerDeathEvent event, Optional<RoundTracking.Hit> hit) {
        var victim = event.getPlayer();
        var killer = hit.map(RoundTracking.Hit::attacker).map(Bukkit::getPlayer);
        String key = switch (event.getDamageSource().getDamageType().getKey().getKey()) {
            case "fall" -> "fall";
            case "out_of_world" -> "void";
            case "lava" -> "lava";
            case "in_fire", "on_fire", "hot_floor" -> "fire";
            case "drown" -> "drowning";
            case "explosion", "player_explosion" -> "explosion";
            case "arrow" -> killer.isPresent() ? "bow" : "generic";
            default -> killer.isPresent() ? "melee" : "generic";
        };
        var name = Placeholder.unparsed("player", victim.getName());
        var attacker = Placeholder.unparsed("killer", killer.map(Player::getName).orElse(""));
        var distance = Formatter.number("distance", hit.map(RoundTracking.Hit::distance).orElse(0));
        int choice = ThreadLocalRandom.current().nextInt();
        var weapon = key.equals("melee") ? "death-lines.weapons." + hit.orElseThrow().weapon().name().toLowerCase(Locale.ROOT) : "";
        return new Death(killer, language -> {
            var localized = messages.forLanguage(language);
            var line = localized.pick("death-lines." + key, choice, name, attacker, distance);
            if (killer.isPresent() && !key.equals("bow") && !key.equals("melee")) {
                line = line.append(localized.get("death-lines.assisted", attacker));
            }
            if (!weapon.isEmpty() && localized.has(weapon)) {
                line = line.append(localized.get("death-lines.weapon", Placeholder.component("weapon", localized.get(weapon))));
            }
            return line;
        });
    }
}

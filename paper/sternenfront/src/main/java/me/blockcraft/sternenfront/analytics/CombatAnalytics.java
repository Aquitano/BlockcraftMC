package me.blockcraft.sternenfront.analytics;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.blockcraft.sternenfront.analytics.CombatStats.Unit;
import me.blockcraft.sternenfront.game.CombatClass;
import me.blockcraft.sternenfront.game.Faction;
import me.blockcraft.sternenfront.game.SternenfrontGame;
import me.blockcraft.sternenfront.hero.Hero;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Feeds a round's fight into {@link CombatStats} and, when the round ends, appends it as one JSON line to
 * {@code analytics/rounds.jsonl} in the plugin's data folder. Diagnostics only: nothing reads the file back.
 */
public final class CombatAnalytics {

    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String FILE = "analytics/rounds.jsonl";
    /** Longer than any blaster's cooldown, so a bot firing at its gun's own pace never counts as circling. */
    private static final int QUIET_TICKS = 30;
    private static final String OTHER = "other";

    public record Side(int players, int bots, int reinforcementsLeft) { }

    public record Round(String endedAt, String map, int durationSeconds, String botDifficulty, String winner,
                        Map<String, Side> factions, Map<String, CombatStats.BotClass> bots,
                        Map<String, CombatStats.PlayerUnit> players, List<CombatStats.HeroLife> heroes) { }

    private final SternenfrontGame game;
    private final boolean enabled;
    private final CombatStats stats;
    private final Map<UUID, Unit> botRoles = new HashMap<>();

    public CombatAnalytics(SternenfrontGame game, boolean enabled, int engagementGapTicks) {
        this.game = game;
        this.enabled = enabled;
        stats = new CombatStats(QUIET_TICKS, engagementGapTicks);
    }

    private static Unit unit(CombatClass role) {
        return switch (role) {
            case SOLDIER -> Unit.SOLDIER;
            case HEAVY -> Unit.HEAVY;
            case SCOUT -> Unit.SCOUT;
            case MEDIC -> Unit.MEDIC;
        };
    }

    private Unit unit(Player player) {
        return game.heroOf(player).isPresent() ? Unit.HERO : game.reinforcementOf(player).isPresent() ? Unit.ELITE
                : unit(game.combatClassOf(player));
    }

    public void botDeployed(Entity body, CombatClass role) {
        if (enabled) {
            botRoles.put(body.getUniqueId(), unit(role));
        }
    }

    public void botLived(CombatClass role, int ticks, boolean seesEnemy, boolean couldFire, boolean moving, long sinceShot,
                         boolean underFire) {
        if (enabled) {
            stats.botLived(unit(role), ticks, seesEnemy, couldFire, moving, sinceShot, underFire);
        }
    }

    public void botShot(CombatClass role, boolean atPlayer) {
        if (enabled) {
            stats.botShot(unit(role), atPlayer);
        }
    }

    public void botReacted(CombatClass role, int ticks) {
        if (enabled) {
            stats.botReacted(unit(role), ticks);
        }
    }

    public void playerShot(Player shooter) {
        if (enabled) {
            stats.playerShot(unit(shooter));
        }
    }

    /** A bolt that reached a fighter, whether or not a guard or a fresh deployment then stopped it. */
    public void hit(LivingEntity shooter, LivingEntity victim) {
        if (!enabled) {
            return;
        }
        if (shooter instanceof Player player) {
            stats.playerHit(unit(player));
            return;
        }
        var role = botRoles.get(shooter.getUniqueId());
        if (role != null) {
            stats.botHit(role, victim instanceof Player);
        }
    }

    public void damaged(EntityDamageEvent event) {
        if (!enabled || !(event.getEntity() instanceof LivingEntity victim)) {
            return;
        }
        double damage = Math.min(event.getFinalDamage(), victim.getHealth() + victim.getAbsorptionAmount());
        var source = event.getDamageSource().getCausingEntity();
        if (victim instanceof Player player) {
            if (!game.isPlaying(player)) {
                return;
            }
            var unit = unit(player);
            var role = source == null ? null : botRoles.get(source.getUniqueId());
            if (role != null) {
                stats.botDamagedPlayer(role, player.getUniqueId(), unit, damage, game.tick());
            }
            if (unit == Unit.HERO) {
                stats.heroDamaged(player.getUniqueId(), sourceName(player, source), damage);
            }
            return;
        }
        var role = botRoles.get(victim.getUniqueId());
        if (role != null && source instanceof Player attacker && game.isPlaying(attacker)) {
            stats.playerDamagedBot(unit(attacker), role, damage);
        }
    }

    private String sourceName(Player victim, Entity source) {
        if (source == null || source.equals(victim)) {
            return OTHER;
        }
        if (source instanceof Player attacker) {
            return "player:" + unit(attacker).key();
        }
        var role = botRoles.get(source.getUniqueId());
        return role == null ? OTHER : "bot:" + role.key();
    }

    /** Before the round takes the victim's hero from them, which decides whose death this counts as. */
    public void playerDied(Player victim, Entity source) {
        if (!enabled) {
            return;
        }
        var role = source == null ? null : botRoles.get(source.getUniqueId());
        if (role != null) {
            stats.botKilledPlayer(role, victim.getUniqueId(), unit(victim), game.tick());
        }
        stats.heroEnded(victim.getUniqueId(), sourceName(victim, source), game.tick());
    }

    public void botDied(CombatClass role, Player killer) {
        if (enabled) {
            stats.playerKilledBot(unit(killer), unit(role));
        }
    }

    public void heroBegan(Player player, Faction faction, Hero hero) {
        if (enabled) {
            stats.heroBegan(player.getUniqueId(), hero.key(), faction.key(), game.tick());
        }
    }

    public void heroLeft(Player player) {
        if (enabled) {
            stats.heroEnded(player.getUniqueId(), "left", game.tick());
        }
    }

    public void roundEnded(String map, String botDifficulty, Optional<Faction> winner, Map<String, Side> factions) {
        if (!enabled) {
            return;
        }
        var report = stats.report(game.tick(), "round-end");
        var round = new Round(Instant.now().toString(), map, (int) (game.tick() / 20), botDifficulty,
                winner.map(Faction::key).orElse("draw"), factions, report.bots(), report.players(), report.heroes());
        var file = game.plugin().getDataFolder().toPath().resolve(FILE);
        var log = game.plugin().getSLF4JLogger();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, JSON.toJson(round) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException error) {
            log.warn("Combat analytics not written to {}: {}", file, error.toString());
        }
        log.info("Combat analytics: {} on {}, {} s, {}", botDifficulty, map, round.durationSeconds(), file);
        report.bots().forEach((role, bot) -> log.info(
                "  bot {}: {} kills / {} deaths against players, damage {} dealt / {} taken, accuracy on players {}, "
                        + "reaction median {} s p90 {} s, time to kill median {} s, circling {} s, exposed under fire {} s of {} s",
                role, bot.killsOnPlayers(), bot.deathsToPlayers(), bot.damageToPlayers(), bot.damageFromPlayers(),
                bot.accuracyOnPlayers(), bot.reactionSeconds().median(), bot.reactionSeconds().p90(),
                bot.timeToKillSeconds().median(), bot.circlingSeconds(), bot.exposedUnderFireSeconds(), bot.fieldSeconds()));
        report.heroes().forEach(life -> log.info("  hero {}: {} s alive, {} damage taken ({} a second), ended by {}",
                life.hero(), life.secondsAlive(), life.damageTaken(), life.damagePerSecond(), life.endedBy()));
    }
}

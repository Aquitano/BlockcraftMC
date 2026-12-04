package me.blockcraft.sternenfront.analytics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * One round's fight between players and bots in numbers: counters per bot class and per player unit, and every hero's
 * life. Times come in as ticks and leave as seconds.
 */
public final class CombatStats {

    private static final double TICKS_PER_SECOND = 20;

    /** What a fighter is: bots are only ever one of the four classes, players also an elite or a hero. */
    public enum Unit {
        SOLDIER, HEAVY, SCOUT, MEDIC, ELITE, HERO;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Nearest-rank median and 90th percentile of {@code count} samples, both 0 without any. */
    public record Distribution(int count, double median, double p90) { }

    public record BotClass(double fieldSeconds, int killsOnPlayers, int deathsToPlayers, double damageToPlayers,
                           double damageFromPlayers, int shots, int hits, double accuracy, int shotsAtPlayers,
                           int hitsOnPlayers, double accuracyOnPlayers, Distribution reactionSeconds,
                           Distribution timeToKillSeconds, double circlingSeconds, double exposedUnderFireSeconds) { }

    public record PlayerUnit(int killsOnBots, int deathsToBots, double damageToBots, double damageFromBots, int shots,
                             int hits, double accuracy) { }

    public record HeroLife(String hero, String faction, double secondsAlive, double damageTaken, double damagePerSecond,
                           String endedBy, Map<String, Double> damageBy) { }

    public record Report(Map<String, BotClass> bots, Map<String, PlayerUnit> players, List<HeroLife> heroes) { }

    static final class Samples {
        private int[] values = new int[16];
        private int count;

        void add(int value) {
            if (count == values.length) {
                values = Arrays.copyOf(values, count * 2);
            }
            values[count++] = value;
        }

        Distribution inSeconds() {
            var sorted = Arrays.copyOf(values, count);
            Arrays.sort(sorted);
            return new Distribution(count, rounded(rank(sorted, 0.5) / TICKS_PER_SECOND), rounded(rank(sorted, 0.9) / TICKS_PER_SECOND));
        }

        private static int rank(int[] sorted, double share) {
            return sorted.length == 0 ? 0 : sorted[Math.max(0, (int) Math.ceil(share * sorted.length) - 1)];
        }
    }

    private static final class Bot {
        private long fieldTicks;
        private int kills;
        private int deaths;
        private double damageDealt;
        private double damageTaken;
        private int shots;
        private int hits;
        private int shotsAtPlayers;
        private int hitsOnPlayers;
        private final Samples reaction = new Samples();
        private final Samples timeToKill = new Samples();
        private long circlingTicks;
        private long exposedTicks;
    }

    private static final class Human {
        private int kills;
        private int deaths;
        private double damageDealt;
        private double damageTaken;
        private int shots;
        private int hits;
    }

    private static final class Engagement {
        private long startedAt;
        private long lastHitAt = Long.MIN_VALUE / 2;
    }

    private static final class OpenLife {
        private final String hero;
        private final String faction;
        private final long since;
        private double damage;
        private final Map<String, Double> damageBy = new LinkedHashMap<>();

        private OpenLife(String hero, String faction, long since) {
            this.hero = hero;
            this.faction = faction;
            this.since = since;
        }
    }

    private final int quietTicks;
    private final int engagementGapTicks;
    private final Map<Unit, Bot> bots = new EnumMap<>(Unit.class);
    private final Map<Unit, Human> players = new EnumMap<>(Unit.class);
    private final Map<UUID, Engagement> engagements = new HashMap<>();
    private final Map<UUID, OpenLife> open = new HashMap<>();
    private final List<HeroLife> heroes = new ArrayList<>();

    /**
     * A bot circles once it has not fired for more than {@code quietTicks}. Bot hits on a player more than
     * {@code engagementGapTicks} apart belong to separate fights, and a kill's time counts from its fight's first hit.
     */
    public CombatStats(int quietTicks, int engagementGapTicks) {
        this.quietTicks = quietTicks;
        this.engagementGapTicks = engagementGapTicks;
        for (var unit : Unit.values()) {
            players.put(unit, new Human());
            if (unit != Unit.ELITE && unit != Unit.HERO) {
                bots.put(unit, new Bot());
            }
        }
    }

    /**
     * {@code ticks} of a bot's life: it circles while it could shoot an enemy it sees, moves and has not fired, and it
     * is exposed while it is under fire with an enemy in its sight.
     */
    public void botLived(Unit role, int ticks, boolean seesEnemy, boolean couldFire, boolean moving, long sinceShot, boolean underFire) {
        var bot = bots.get(role);
        bot.fieldTicks += ticks;
        if (seesEnemy && couldFire && moving && sinceShot > quietTicks) {
            bot.circlingTicks += ticks;
        }
        if (seesEnemy && underFire) {
            bot.exposedTicks += ticks;
        }
    }

    public void botShot(Unit role, boolean atPlayer) {
        var bot = bots.get(role);
        bot.shots++;
        if (atPlayer) {
            bot.shotsAtPlayers++;
        }
    }

    public void botHit(Unit role, boolean player) {
        var bot = bots.get(role);
        bot.hits++;
        if (player) {
            bot.hitsOnPlayers++;
        }
    }

    public void botReacted(Unit role, int ticks) {
        bots.get(role).reaction.add(ticks);
    }

    public void playerShot(Unit unit) {
        players.get(unit).shots++;
    }

    public void playerHit(Unit unit) {
        players.get(unit).hits++;
    }

    public void botDamagedPlayer(Unit role, UUID player, Unit unit, double damage, long tick) {
        bots.get(role).damageDealt += damage;
        players.get(unit).damageTaken += damage;
        var engagement = engagements.computeIfAbsent(player, ignored -> new Engagement());
        if (tick - engagement.lastHitAt > engagementGapTicks) {
            engagement.startedAt = tick;
        }
        engagement.lastHitAt = tick;
    }

    public void playerDamagedBot(Unit unit, Unit role, double damage) {
        players.get(unit).damageDealt += damage;
        bots.get(role).damageTaken += damage;
    }

    public void botKilledPlayer(Unit role, UUID player, Unit unit, long tick) {
        var bot = bots.get(role);
        bot.kills++;
        players.get(unit).deaths++;
        var engagement = engagements.remove(player);
        if (engagement != null && tick - engagement.lastHitAt <= engagementGapTicks) {
            bot.timeToKill.add((int) (tick - engagement.startedAt));
        }
    }

    public void playerKilledBot(Unit unit, Unit role) {
        players.get(unit).kills++;
        bots.get(role).deaths++;
    }

    public void heroBegan(UUID player, String hero, String faction, long tick) {
        open.put(player, new OpenLife(hero, faction, tick));
    }

    public void heroDamaged(UUID player, String source, double damage) {
        var life = open.get(player);
        if (life != null) {
            life.damage += damage;
            life.damageBy.merge(source, damage, Double::sum);
        }
    }

    /** Closes the hero's life if one is open, so whoever names the cause first wins. */
    public void heroEnded(UUID player, String cause, long tick) {
        var life = open.remove(player);
        if (life != null) {
            heroes.add(closed(life, cause, tick));
        }
    }

    /** Everything so far; heroes still alive at {@code tick} end by {@code stillAlive}. */
    public Report report(long tick, String stillAlive) {
        var botClasses = new LinkedHashMap<String, BotClass>();
        bots.forEach((unit, bot) -> botClasses.put(unit.key(), new BotClass(seconds(bot.fieldTicks), bot.kills, bot.deaths,
                rounded(bot.damageDealt), rounded(bot.damageTaken), bot.shots, bot.hits, share(bot.hits, bot.shots),
                bot.shotsAtPlayers, bot.hitsOnPlayers, share(bot.hitsOnPlayers, bot.shotsAtPlayers), bot.reaction.inSeconds(),
                bot.timeToKill.inSeconds(), seconds(bot.circlingTicks), seconds(bot.exposedTicks))));
        var units = new LinkedHashMap<String, PlayerUnit>();
        players.forEach((unit, human) -> units.put(unit.key(), new PlayerUnit(human.kills, human.deaths,
                rounded(human.damageDealt), rounded(human.damageTaken), human.shots, human.hits, share(human.hits, human.shots))));
        var lives = new ArrayList<>(heroes);
        open.values().forEach(life -> lives.add(closed(life, stillAlive, tick)));
        return new Report(botClasses, units, lives);
    }

    private static HeroLife closed(OpenLife life, String cause, long tick) {
        double alive = (tick - life.since) / TICKS_PER_SECOND;
        var damageBy = new LinkedHashMap<String, Double>();
        life.damageBy.forEach((source, damage) -> damageBy.put(source, rounded(damage)));
        return new HeroLife(life.hero, life.faction, rounded(alive), rounded(life.damage),
                alive <= 0 ? 0 : rounded(life.damage / alive), cause, damageBy);
    }

    private static double seconds(long ticks) {
        return rounded(ticks / TICKS_PER_SECOND);
    }

    private static double share(int part, int whole) {
        return whole == 0 ? 0 : Math.round(1000.0 * part / whole) / 1000.0;
    }

    private static double rounded(double value) {
        return Math.round(value * 100) / 100.0;
    }
}

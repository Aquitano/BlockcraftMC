package me.blockcraft.zombies.config;

import me.blockcraft.api.config.BundledDefaults;
import me.blockcraft.zombies.game.Boon;
import me.blockcraft.zombies.game.Difficulty;
import me.blockcraft.zombies.game.Perk;
import me.blockcraft.zombies.game.EnemyKind;
import me.blockcraft.zombies.game.QuestPart;
import me.blockcraft.zombies.game.WaveEvent;
import me.blockcraft.zombies.game.WavePlan;
import me.blockcraft.zombies.game.Weapon;
import me.blockcraft.zombies.game.boss.BossSpec;
import me.blockcraft.common.config.StrictConfig;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.TreeMap;
import java.util.Map;

public record ZombiesConfig(int maxPlayers, int startingGold, int intermissionSeconds, int waveSeconds,
                            int bleedTicks, int reviveTicks, double reviveRadius, int protectionTicks,
                            int hitGold, int killGold, int repairGold, int repairLimit, int clearGold,
                            int repairTicks, int breakTicks, int killCoins, int waveCoins, int winCoins,
                            int ammoPrice, int armorPrice, int upgradePrice, int mysteryPrice,
                            int powerPrice, int teamRevivePrice, double dropChance, int powerupTicks, int powerupsPerWave, int powerupGapTicks,
                            int noteCoins, int healthRegenTicks, double extraHealth, double headshotMultiplier, double knifeDamage, int knifeCooldownTicks, int damageImmunityTicks,
                            double burnDamage, int burnTicks,
                            Waves waves, Map<Weapon, Gun> guns, Map<Perk, Integer> perks, Map<EnemyKind, Enemy> enemies, Exploder exploder,
                            Map<EnemyKind, BossSpec> bosses, Quest quest,
                            Events events, Abilities abilities, Burrower burrower, Mystery mystery, Armory armory, Presentation presentation,
                            Map<Difficulty, RunRules> difficulties, Map<String, RunRules> situations, Pacing pacing, Boons boons,
                            Grenades grenades, int maxSpecialsEarlier) {

    /**
     * A wave comes in {@code surges} parts, each spawned {@code surgeSpeed} times the plan's spawn pause apart, with
     * {@code breatherTicks} between parts that end early once the field is clear.
     */
    public record Pacing(int surges, double surgeSpeed, int breatherTicks) { }

    /** {@code perDrop} for every fighter from the power-up, up to {@code max}; {@code damage} at the centre, scaled by the wave. */
    public record Grenades(int perDrop, int max, double damage, double radius, double speed) { }

    /** After every {@code every}th wave each fighter picks one of {@code choices} boons they lack. */
    public record Boons(int every, int choices, Map<Boon, Double> values) {

        public double value(Boon boon) {
            return values.get(boon);
        }
    }

    /** The last {@code stragglers} enemies of a wave move at least at {@code stragglerSpeed}. */
    public record Waves(int total, int baseEnemies, int enemiesPerWave, double extraPlayer, double healthPerExtraPlayer,
                        double spawnTicksPerExtraPlayer, double healthPerWave, double damagePerWave,
                        int spawnTicks, double spawnTicksPerWave, int minimumSpawnTicks, int maxAlive, int bossEvery,
                        Late late, Hounds hounds, int stragglers, double stragglerSpeed) { }

    /** Every wave after {@code from} adds these on top of the per-wave growth. */
    public record Late(int from, double healthPerWave, double healthPerExtraPlayer, double spawnTicksPerWave) { }

    /** From wave {@code first}, every {@code every}th wave that is no boss wave sends only hellhounds, {@code share} as many. */
    public record Hounds(int first, int every, double share) { }

    /**
     * {@code burnDamage} per second for {@code burnTicks} after a hit; 0 for a gun that does not set fire. No price keeps
     * it out of the armory; {@code mysteryWeight} is its chance at the mystery box next to the other guns the buyer lacks.
     */
    public record Gun(int price, double damage, double range, int pellets, double spread,
                      int clip, int reserve, int cooldownTicks, int reloadTicks, double upgradeMultiplier,
                      double burnDamage, int burnTicks, double mysteryWeight) { }

    /**
     * In mixed waves the kind's {@code weight} at its {@code firstWave} moves evenly to {@code lateWeight} at the final
     * wave. {@code slowTicks} is how long its touch slows a player; 0 for a kind that does not slow. {@code scale}
     * sizes its body and its hitbox.
     */
    public record Enemy(int firstWave, double health, double damage, double speed, double weight, double lateWeight,
                        int slowTicks, double scale) {

        public double weightAt(int wave, int finalWave) {
            if (wave < firstWave) {
                return 0;
            }
            double progress = finalWave <= firstWave ? 1 : Math.min(1, (wave - firstWave) / (double) (finalWave - firstWave));
            return weight + (lateWeight - weight) * progress;
        }
    }

    /** The guns the armory sells: those with a price. */
    public List<Weapon> forSale() {
        return Arrays.stream(Weapon.values()).filter(weapon -> guns.get(weapon).price() > 0).toList();
    }

    /** Each kind's weight in a mixed wave; bosses come only on their own. */
    public Map<EnemyKind, Double> mix(int wave) {
        return mix(wave, RunRules.NONE);
    }

    /** The mix as {@code rules} bend it: kinds join earlier, and a kind that has joined gets the added weight. */
    public Map<EnemyKind, Double> mix(int wave, RunRules rules) {
        int shifted = wave + Math.min(rules.specialsEarlier(), maxSpecialsEarlier);
        var weights = new EnumMap<EnemyKind, Double>(EnemyKind.class);
        enemies.forEach((kind, enemy) -> {
            if (!bosses.containsKey(kind)) {
                double weight = enemy.weightAt(shifted, waves.total());
                weights.put(kind, shifted >= enemy.firstWave() ? weight + rules.kinds().getOrDefault(kind, 0.0) : weight);
            }
        });
        return weights;
    }

    /**
     * An exploder within {@code triggerRange} of a player lights its fuse and rushes at {@code rushSpeed}; after
     * {@code fuseTicks} it blasts everyone in sight within {@code radius}, harder the closer they stand.
     */
    public record Exploder(double triggerRange, int fuseTicks, double rushSpeed, double radius, double knockback) { }

    /**
     * From {@code fromWave}, a wave that is neither a boss nor a hound wave gets one event with {@code chance}, picked
     * by {@code weights}. A mid-wave event strikes once a random share between {@code earliestShare} and
     * {@code latestShare} of the wave has spawned.
     */
    public record Events(int fromWave, double chance, double earliestShare, double latestShare, Map<WaveEvent.Kind, Double> weights,
                         BloodMoon bloodMoon, PowerOutage powerOutage, Bounty bounty, ToxicFog toxicFog) {

        /** The events this wave may get, by weight; the outage needs bought power and the fog a second open room to flee to. */
        public Map<WaveEvent.Kind, Double> choices(WavePlan plan, boolean powered, int openRooms) {
            var choices = new EnumMap<WaveEvent.Kind, Double>(WaveEvent.Kind.class);
            if (plan.boss() || plan.hounds() || plan.wave() < fromWave) {
                return choices;
            }
            weights.forEach((kind, weight) -> {
                boolean possible = switch (kind) {
                    case POWER_OUTAGE -> powered;
                    case TOXIC_FOG -> openRooms > 1;
                    case BLOOD_MOON, BOUNTY -> true;
                };
                if (possible && weight > 0) {
                    choices.put(kind, weight);
                }
            });
            return choices;
        }
    }

    public record BloodMoon(double speedMultiplier, int goldMultiplier) { }

    /** A fighter sneaking within {@code radius} of the generator for {@code fixTicks} restores the power and earns {@code gold}. */
    public record PowerOutage(int fixTicks, double radius, int gold, int darknessTicks) { }

    public record Bounty(int gold, int ticks) { }

    /** After {@code warningTicks} the room fills for {@code ticks}; every {@code pulseTicks} a fighter inside takes {@code damage}. */
    public record ToxicFog(int warningTicks, int ticks, int pulseTicks, double damage, int slowTicks) { }

    /** What the special kinds do beyond chasing and biting, each read from {@code abilities.<kind>}. */
    public record Abilities(Arsonist arsonist, ShieldBearer shieldBearer, Breeder breeder, Frost frost, Crawler crawler,
                            Electric electric, Shadow shadow, Pouncer pouncer, Ram ram, Scavenger scavenger) { }

    /**
     * Stays between {@code keepDistance} and {@code throwRange} from the nearest fighter and every {@code throwTicks}
     * lobs a Molotov that lands after {@code flightTicks}. The ground then burns within {@code fireRadius} for
     * {@code fireTicks}, and every {@code pulseTicks} it deals the kind's damage to a fighter standing in it.
     */
    public record Arsonist(double keepDistance, double throwRange, int throwTicks, int flightTicks, double fireRadius,
                           int fireTicks, int pulseTicks) { }

    /** A hit from a shooter within {@code frontAngle} degrees of where it faces loses {@code blockedShare} of its damage. */
    public record ShieldBearer(double frontAngle, double blockedShare) { }

    /** Bursts into {@code brood} crawlers when it dies. */
    public record Breeder(int brood) { }

    /** A touch adds {@code touchFreezeTicks} of frost, the aura within {@code auraRadius} {@code auraFreezeTicks}; both slow at {@code slowness}. */
    public record Frost(double auraRadius, int auraFreezeTicks, int touchFreezeTicks, int slowness) { }

    /** Comes in packs of up to {@code pack}, each one enemy of the wave. */
    public record Crawler(int pack) { }

    /**
     * Every {@code zapTicks} it zaps the nearest fighter within {@code range}. The zap jumps up to {@code jumps} times
     * to the next fighter within {@code jumpRange}, each jump dealing {@code jumpShare} of the one before.
     */
    public record Electric(int zapTicks, double range, int jumps, double jumpRange, double jumpShare) { }

    /** Freezes while a fighter with line of sight looks at it within {@code watchAngle} degrees. */
    public record Shadow(double watchAngle) { }

    /**
     * Goes for a fighter with no teammate within {@code aloneRadius}. Within {@code leapRange} it crouches for
     * {@code windupTicks} and leaps; a fighter it lands on is pinned, cannot shoot and takes the kind's damage every
     * {@code pulseTicks}, until a teammate hits it or {@code pinTicks} pass ({@code soloPinTicks} in solo play).
     */
    public record Pouncer(double leapRange, double aloneRadius, int windupTicks, int cooldownTicks, int pinTicks,
                          int soloPinTicks, int pulseTicks) { }

    /**
     * Within {@code chargeRange} it paws the ground for {@code windupTicks}, then charges in a straight line at
     * {@code chargeSpeed} blocks a tick for up to {@code chargeTicks}, hitting every fighter in its way. Running into a
     * wall stuns it for {@code stunTicks}, when hits deal {@code stunnedMultiplier}; otherwise a hit from within
     * {@code frontAngle} degrees of its face deals only {@code frontShare}. Its charge smashes a window's boards at once.
     */
    public record Ram(double chargeRange, int windupTicks, double chargeSpeed, int chargeTicks, int stunTicks,
                      double frontAngle, double frontShare, double stunnedMultiplier, double knockback, int cooldownTicks) { }

    /**
     * Comes in packs of up to {@code pack} and, while the power is on, runs for the generator: once scavengers within
     * {@code gnawRadius} of it have gnawed for {@code gnawTicks} together, the power fails.
     */
    public record Scavenger(int pack, double gnawRadius, int gnawTicks) { }

    /**
     * From {@code fromWave} something lives under the floor. A fighter who stays within {@code radius} blocks of one
     * spot feels it rumble after {@code rumbleTicks}; at {@code strikeTicks} its head breaks out there, sized
     * {@code scale}, and bites everyone close for {@code damage}. Then it rests for {@code restTicks}.
     */
    public record Burrower(int fromWave, double radius, int rumbleTicks, int strikeTicks, int restTicks, double damage, float scale) { }

    /**
     * The mystery box's gun rises {@code riseHeight} blocks over {@code riseTicks} and changes for {@code rollTicks};
     * the buyer then has {@code takeTicks} to take it before it sinks back over {@code sinkTicks}.
     */
    public record Mystery(int riseTicks, double riseHeight, int rollTicks, int takeTicks, int sinkTicks, float scale) { }

    /** An armory's guns turn once every {@code spinTicks} in a ring of {@code radius} blocks, {@code height} blocks above it. */
    public record Armory(double height, double radius, float scale, int spinTicks) { }

    /**
     * The Kammer 7 quest on a map whose arena has a quest section. A fighter within {@code pickupRadius} of a part takes
     * it; one sneaking within {@code controlsRadius} of the lift controls for {@code repairTicks} with the power on
     * repairs the lift. A click or sneak there then calls it, and it leaves {@code countdownTicks} after every fighter
     * on their feet stands on its platform, waits at the top for {@code holdTicks} and glides down for {@code glideTicks}.
     * The gallery stairs come down over {@code collapseTicks} with dust for {@code dustTicks}, and the tunnel caves in
     * with {@code rubble} at the latest {@code tunnelTicks} after the arrival. A boss gone without dying breaks out again
     * after {@code breakoutTicks},
     * and the run is won {@code victoryTicks} after it falls. Its first kill pays {@code coins}.
     */
    public record Quest(Map<QuestPart, Material> items, double pickupRadius, double controlsRadius, int repairTicks,
                        int countdownTicks, int holdTicks, int glideTicks, int collapseTicks, int dustTicks, int tunnelTicks, List<Material> rubble,
                        int breakoutTicks, int victoryTicks, int coins) { }

    public record Presentation(boolean enabled, int outageAccentTicks, int ambientTicks, float ambientVolume,
                               int recoveryTicks, int ringPoints, double reviveRadius, int hitMarkerTicks) { }

    /** Only the {@code bosses} section, read as strictly as at the start, for /zdebug to reload. */
    public static Map<EnemyKind, BossSpec> bosses(ConfigurationSection section) {
        return BossSpecs.from(BundledDefaults.strict(section));
    }

    public static ZombiesConfig from(ConfigurationSection section) {
        var yaml = BundledDefaults.strict(section);
        var waves = new Waves(positive(yaml, "waves.total"), positive(yaml, "waves.base-enemies"),
                positive(yaml, "waves.enemies-per-wave"), Math.max(0, yaml.decimal("waves.extra-player")),
                Math.max(0, yaml.decimal("waves.health-per-extra-player")),
                Math.max(0, yaml.decimal("waves.spawn-ticks-per-extra-player")),
                Math.max(0, yaml.decimal("waves.health-per-wave")), Math.max(0, yaml.decimal("waves.damage-per-wave")),
                positive(yaml, "waves.spawn-ticks"),
                Math.max(0, yaml.decimal("waves.spawn-ticks-per-wave")), positive(yaml, "waves.minimum-spawn-ticks"),
                positive(yaml, "waves.max-alive"), positive(yaml, "waves.boss-every"),
                new Late(positive(yaml, "waves.late.from"), Math.max(0, yaml.decimal("waves.late.health-per-wave")),
                        Math.max(0, yaml.decimal("waves.late.health-per-extra-player")),
                        Math.max(0, yaml.decimal("waves.late.spawn-ticks-per-wave"))),
                new Hounds(positive(yaml, "waves.hounds.first"), positive(yaml, "waves.hounds.every"),
                        Math.clamp(yaml.decimal("waves.hounds.share"), 0.1, 1)),
                Math.max(0, yaml.integer("waves.stragglers")), Math.clamp(yaml.decimal("waves.straggler-speed"), 0.05, 0.6));
        var guns = new EnumMap<Weapon, Gun>(Weapon.class);
        for (var weapon : Weapon.values()) {
            String path = "weapons." + weapon.key() + ".";
            guns.put(weapon, new Gun(Math.max(0, (int) optional(yaml, path + "price")), Math.max(0.1, yaml.decimal(path + "damage")),
                    Math.max(1, yaml.decimal(path + "range")), Math.clamp(yaml.integer(path + "pellets"), 1, 16),
                    Math.clamp(yaml.decimal(path + "spread"), 0, 0.5), positive(yaml, path + "clip"),
                    positive(yaml, path + "reserve"), positive(yaml, path + "cooldown-ticks"), positive(yaml, path + "reload-ticks"),
                    Math.max(1, yaml.decimal(path + "upgrade-multiplier")), Math.max(0, optional(yaml, path + "burn-damage")),
                    Math.max(0, (int) optional(yaml, path + "burn-seconds")) * 20, Math.max(0, optional(yaml, path + "mystery-weight"))));
        }
        var perks = new EnumMap<Perk, Integer>(Perk.class);
        for (var perk : Perk.values()) {
            perks.put(perk, positive(yaml, "perks." + perk.key()));
        }
        var enemies = new EnumMap<EnemyKind, Enemy>(EnemyKind.class);
        for (var kind : EnemyKind.values()) {
            String path = "enemies." + kind.key() + ".";
            enemies.put(kind, new Enemy(positive(yaml, path + "first-wave"), Math.max(1, yaml.decimal(path + "health")),
                    Math.max(1, yaml.decimal(path + "damage")), Math.clamp(yaml.decimal(path + "speed"), 0.05, 0.6),
                    Math.max(0, yaml.decimal(path + "weight")), Math.max(0, yaml.has(path + "late-weight") ? yaml.decimal(path + "late-weight") : yaml.decimal(path + "weight")),
                    Math.max(0, (int) optional(yaml, path + "slow-seconds")) * 20, Math.clamp(yaml.has(path + "scale") ? yaml.decimal(path + "scale") : 1, 0.3, 3)));
        }
        return new ZombiesConfig(Math.clamp(yaml.integer("players.max"), 1, 4), positive(yaml, "gold.start"),
                positive(yaml, "countdown.intermission"), positive(yaml, "countdown.wave-limit"),
                positive(yaml, "revive.bleed-seconds") * 20, positive(yaml, "revive.hold-seconds") * 20,
                Math.clamp(yaml.decimal("revive.radius"), 1, 5), positive(yaml, "revive.protection-seconds") * 20,
                positive(yaml, "gold.hit"), positive(yaml, "gold.kill"), positive(yaml, "gold.repair"),
                positive(yaml, "gold.repair-limit-per-wave"), positive(yaml, "gold.wave-clear"),
                positive(yaml, "barricades.repair-ticks"), positive(yaml, "barricades.break-ticks"),
                Math.max(0, yaml.integer("rewards.kill")), Math.max(0, yaml.integer("rewards.wave")), Math.max(0, yaml.integer("rewards.win")),
                positive(yaml, "prices.ammo"), positive(yaml, "prices.armor"), positive(yaml, "prices.upgrade"),
                positive(yaml, "prices.mystery"), positive(yaml, "prices.power"), positive(yaml, "prices.team-revive"),
                Math.clamp(yaml.decimal("powerups.drop-chance"), 0, 1), positive(yaml, "powerups.seconds") * 20, positive(yaml, "powerups.max-per-wave"),
                Math.max(0, yaml.integer("powerups.min-gap-seconds")) * 20,
                Math.max(0, yaml.integer("rewards.note")), positive(yaml, "regeneration.delay-seconds") * 20, Math.max(0, yaml.decimal("perks.extra-health-bonus")),
                Math.max(1, yaml.decimal("combat.headshot-multiplier")), Math.max(1, yaml.decimal("combat.knife-damage")), Math.max(1, yaml.integer("combat.knife-cooldown-ticks")),
                positive(yaml, "combat.damage-immunity-ticks"),
                Math.max(0, yaml.decimal("combat.burn-damage")), Math.max(0, yaml.integer("combat.burn-seconds")) * 20,
                waves, Map.copyOf(guns), Map.copyOf(perks), Map.copyOf(enemies),
                new Exploder(Math.clamp(yaml.decimal("exploder.trigger-range"), 1, 8), positive(yaml, "exploder.fuse-ticks"),
                        Math.clamp(yaml.decimal("exploder.rush-speed"), 0.05, 0.6), Math.clamp(yaml.decimal("exploder.radius"), 1, 8),
                        Math.max(0, yaml.decimal("exploder.knockback"))),
                BossSpecs.from(yaml), quest(yaml),
                events(yaml), abilities(yaml),
                new Burrower(positive(yaml, "burrower.from-wave"), Math.clamp(yaml.decimal("burrower.radius"), 1, 8),
                        positive(yaml, "burrower.rumble-seconds") * 20,
                        Math.max(positive(yaml, "burrower.rumble-seconds") + 1, positive(yaml, "burrower.strike-seconds")) * 20,
                        positive(yaml, "burrower.rest-seconds") * 20, Math.max(0, yaml.decimal("burrower.damage")),
                        (float) Math.clamp(yaml.decimal("burrower.scale"), 0.3, 2)),
                new Mystery(positive(yaml, "mystery.rise-ticks"), Math.clamp(yaml.decimal("mystery.rise-height"), 0.2, 2),
                        positive(yaml, "mystery.roll-seconds") * 20, positive(yaml, "mystery.take-seconds") * 20,
                        positive(yaml, "mystery.sink-ticks"), (float) Math.clamp(yaml.decimal("mystery.scale"), 0.2, 2)),
                new Armory(Math.clamp(yaml.decimal("armory.height"), 0, 4), Math.clamp(yaml.decimal("armory.radius"), 0, 2),
                        (float) Math.clamp(yaml.decimal("armory.scale"), 0.2, 2), positive(yaml, "armory.spin-seconds") * 20),
                new Presentation(yaml.flag("presentation.enabled"),
                        Math.clamp(yaml.integer("presentation.outage-accent-ticks"), 0, 60),
                        Math.clamp(yaml.integer("presentation.outage-ambient-ticks"), 20, 200),
                        (float) Math.clamp(yaml.decimal("presentation.outage-ambient-volume"), 0, 1),
                        Math.clamp(yaml.integer("presentation.recovery-ticks"), 0, 60),
                        Math.clamp(yaml.integer("presentation.ring-points"), 8, 32),
                        Math.clamp(yaml.decimal("presentation.revive-radius"), 0.3, 1.5),
                        Math.clamp(yaml.integer("presentation.hit-marker-ticks"), 1, 20)),
                difficulties(yaml), situations(yaml),
                new Pacing(Math.clamp(yaml.integer("pacing.surges"), 1, 10), Math.clamp(yaml.decimal("pacing.surge-speed"), 0.2, 1),
                        Math.max(0, yaml.integer("pacing.breather-seconds")) * 20),
                boons(yaml),
                new Grenades(positive(yaml, "grenades.per-drop"), positive(yaml, "grenades.max"), Math.max(1, yaml.decimal("grenades.damage")),
                        Math.clamp(yaml.decimal("grenades.radius"), 1, 10), Math.clamp(yaml.decimal("grenades.speed"), 0.3, 3)),
                Math.max(0, yaml.integer("waves.max-specials-earlier")));
    }

    private static Quest quest(StrictConfig yaml) {
        var items = new EnumMap<QuestPart, Material>(QuestPart.class);
        for (var part : QuestPart.values()) {
            var item = Material.matchMaterial(yaml.text("quest.items." + part.key()));
            if (item == null) {
                throw new IllegalStateException(yaml.file() + ": quest.items." + part.key() + " must be an item");
            }
            items.put(part, item);
        }
        var rubble = yaml.texts("quest.rubble").stream().map(name -> {
            var block = Material.matchMaterial(name);
            if (block == null) {
                throw new IllegalStateException(yaml.file() + ": quest.rubble names no block: " + name);
            }
            return block;
        }).toList();
        if (rubble.isEmpty()) {
            throw new IllegalStateException(yaml.file() + ": quest.rubble needs a block");
        }
        return new Quest(Map.copyOf(items), Math.clamp(yaml.decimal("quest.pickup-radius"), 0.5, 4),
                Math.clamp(yaml.decimal("quest.controls-radius"), 1, 5), positive(yaml, "quest.repair-seconds") * 20,
                positive(yaml, "quest.countdown-seconds") * 20, positive(yaml, "quest.descent-hold-ticks"),
                positive(yaml, "quest.descent-glide-ticks"),
                positive(yaml, "quest.collapse-ticks"), Math.max(0, yaml.integer("quest.dust-seconds")) * 20,
                Math.max(0, yaml.integer("quest.tunnel-seconds")) * 20, rubble,
                Math.max(0, yaml.integer("quest.breakout-seconds")) * 20,
                Math.max(0, yaml.integer("quest.victory-seconds")) * 20, Math.max(0, yaml.integer("quest.coins")));
    }

    private static Boons boons(StrictConfig yaml) {
        var values = new EnumMap<Boon, Double>(Boon.class);
        for (var boon : Boon.values()) {
            values.put(boon, Math.max(0, yaml.decimal("boons.values." + boon.key())));
        }
        return new Boons(positive(yaml, "boons.every"), Math.clamp(yaml.integer("boons.choices"), 1, Boon.values().length), Map.copyOf(values));
    }

    private static Map<Difficulty, RunRules> difficulties(StrictConfig yaml) {
        var difficulties = new EnumMap<Difficulty, RunRules>(Difficulty.class);
        for (var difficulty : Difficulty.values()) {
            difficulties.put(difficulty, RunRules.from(yaml.section("difficulties").section(difficulty.key())));
        }
        return Map.copyOf(difficulties);
    }

    /** Each run draws one; an operator's file adds situations to the bundled ones. */
    private static Map<String, RunRules> situations(StrictConfig yaml) {
        var section = yaml.section("situations");
        var situations = new TreeMap<String, RunRules>();
        section.keys().forEach(key -> situations.put(key, RunRules.from(section.section(key))));
        if (situations.isEmpty()) {
            throw new IllegalArgumentException("Zombies needs at least one situation under 'situations'");
        }
        return Collections.unmodifiableMap(situations);
    }

    private static Abilities abilities(StrictConfig yaml) {
        double keepDistance = Math.clamp(yaml.decimal("abilities.arsonist.keep-distance"), 2, 16);
        return new Abilities(
                new Arsonist(keepDistance, Math.clamp(yaml.decimal("abilities.arsonist.throw-range"), keepDistance + 1, 24),
                        positive(yaml, "abilities.arsonist.throw-ticks"), Math.clamp(yaml.integer("abilities.arsonist.flight-ticks"), 5, 60),
                        Math.clamp(yaml.decimal("abilities.arsonist.fire-radius"), 0.5, 5), positive(yaml, "abilities.arsonist.fire-seconds") * 20,
                        positive(yaml, "abilities.arsonist.pulse-ticks")),
                new ShieldBearer(Math.clamp(yaml.decimal("abilities.shield_bearer.front-angle"), 0, 180),
                        Math.clamp(yaml.decimal("abilities.shield_bearer.blocked-share"), 0, 1)),
                new Breeder(Math.clamp(yaml.integer("abilities.breeder.brood"), 0, 8)),
                new Frost(Math.clamp(yaml.decimal("abilities.frost.aura-radius"), 0, 8), Math.max(0, yaml.integer("abilities.frost.aura-freeze-ticks")),
                        Math.max(0, yaml.integer("abilities.frost.touch-freeze-ticks")), Math.clamp(yaml.integer("abilities.frost.slowness"), 0, 4)),
                new Crawler(Math.clamp(yaml.integer("abilities.crawler.pack"), 1, 6)),
                new Electric(positive(yaml, "abilities.electric.zap-ticks"), Math.clamp(yaml.decimal("abilities.electric.range"), 1, 24),
                        Math.clamp(yaml.integer("abilities.electric.jumps"), 0, 3), Math.clamp(yaml.decimal("abilities.electric.jump-range"), 0, 8),
                        Math.clamp(yaml.decimal("abilities.electric.jump-share"), 0, 1)),
                new Shadow(Math.clamp(yaml.decimal("abilities.shadow.watch-angle"), 5, 90)),
                new Pouncer(Math.clamp(yaml.decimal("abilities.pouncer.leap-range"), 2, 12),
                        Math.clamp(yaml.decimal("abilities.pouncer.alone-radius"), 0, 16), positive(yaml, "abilities.pouncer.windup-ticks"),
                        positive(yaml, "abilities.pouncer.cooldown-ticks"), positive(yaml, "abilities.pouncer.pin-seconds") * 20,
                        positive(yaml, "abilities.pouncer.solo-pin-seconds") * 20, positive(yaml, "abilities.pouncer.pulse-ticks")),
                new Ram(Math.clamp(yaml.decimal("abilities.ram.charge-range"), 3, 24), positive(yaml, "abilities.ram.windup-ticks"),
                        Math.clamp(yaml.decimal("abilities.ram.charge-speed"), 0.2, 1.5), positive(yaml, "abilities.ram.charge-ticks"),
                        positive(yaml, "abilities.ram.stun-seconds") * 20, Math.clamp(yaml.decimal("abilities.ram.front-angle"), 0, 180),
                        Math.clamp(yaml.decimal("abilities.ram.front-share"), 0, 1), Math.max(1, yaml.decimal("abilities.ram.stunned-multiplier")),
                        Math.max(0, yaml.decimal("abilities.ram.knockback")), positive(yaml, "abilities.ram.cooldown-ticks")),
                new Scavenger(Math.clamp(yaml.integer("abilities.scavenger.pack"), 1, 6),
                        Math.clamp(yaml.decimal("abilities.scavenger.gnaw-radius"), 1, 5), positive(yaml, "abilities.scavenger.gnaw-seconds") * 20));
    }

    private static Events events(StrictConfig yaml) {
        var weights = new EnumMap<WaveEvent.Kind, Double>(WaveEvent.Kind.class);
        for (var kind : WaveEvent.Kind.values()) {
            weights.put(kind, Math.max(0, yaml.decimal("events." + kind.key() + ".weight")));
        }
        double earliest = Math.clamp(yaml.decimal("events.earliest-share"), 0, 0.9);
        return new Events(positive(yaml, "events.from-wave"), Math.clamp(yaml.decimal("events.chance"), 0, 1),
                earliest, Math.clamp(yaml.decimal("events.latest-share"), earliest, 0.9), Map.copyOf(weights),
                new BloodMoon(Math.clamp(yaml.decimal("events.blood_moon.speed-multiplier"), 1, 2),
                        positive(yaml, "events.blood_moon.gold-multiplier")),
                new PowerOutage(positive(yaml, "events.power_outage.fix-seconds") * 20,
                        Math.clamp(yaml.decimal("events.power_outage.radius"), 1, 5), Math.max(0, yaml.integer("events.power_outage.gold")),
                        Math.max(0, yaml.integer("events.power_outage.darkness-seconds")) * 20),
                new Bounty(Math.max(0, yaml.integer("events.bounty.gold")), positive(yaml, "events.bounty.seconds") * 20),
                new ToxicFog(positive(yaml, "events.toxic_fog.warning-seconds") * 20, positive(yaml, "events.toxic_fog.seconds") * 20,
                        positive(yaml, "events.toxic_fog.pulse-ticks"), Math.max(0, yaml.decimal("events.toxic_fog.damage")),
                        Math.max(0, yaml.integer("events.toxic_fog.slow-seconds")) * 20));
    }

    /** A weapon or enemy leaves out a price, burn, mystery weight or slow it does not have. */
    private static double optional(StrictConfig yaml, String path) {
        return yaml.has(path) ? yaml.decimal(path) : 0;
    }

    private static int positive(StrictConfig yaml, String path) {
        return Math.max(1, yaml.integer(path));
    }
}

package me.blockcraft.sternenfront.bot;

import me.blockcraft.api.config.BundledDefaults;
import org.bukkit.configuration.ConfigurationSection;

import java.util.EnumMap;
import java.util.Map;

public record BotConfig(boolean enabled, int perTeam, double range, double visionAngle, int memoryTicks, int recheckTicks,
                        double hearingRange, double footstepRange, int alarmTicks,
                        double idleTurnDegrees, double stepHeight, int boundaryGraceTicks,
                        int killPoints, int healTicks, double healAmount, Marksman marksman,
                        Shaken shaken, Medic medic, Cover cover, Peeking peeking, Burst burst, Timing timing, RetreatFire retreatFire, Smart smart, Voice voice, HurtSound hurtSound, Squad squad, BotDifficulty difficulty,
                        Map<BotDifficulty, Tuning> profiles) {

    /** How far a bot with a long rifle sees, and the share of its profile's aim spread it keeps. */
    public record Marksman(double sightRange, double aimShare) { }

    /**
     * A body hit undoes {@code hitFlinch} of a bot's aim settling. A passing enemy bolt adds up to {@code nearMiss} of
     * suppression, to at most {@code max}, which fades from full over {@code fadeTicks} and widens its spread by
     * {@code spread} times itself.
     */
    public record Shaken(double hitFlinch, double nearMiss, double max, int fadeTicks, double spread) { }

    public record Medic(int pursuitTicks, int retryTicks) { }

    public record Cover(double searchRadius, int holdTicks, int peekTicks) { }

    /**
     * A fit bot in contact fights from cover within {@code coverRadius} blocks, peeking from a spot within {@code reach}
     * blocks of it. It picks another peek spot with {@code shiftChance} a peek, another cover with
     * {@code repositionChance} each time it ducks back, and looks for cover at most once in {@code seekTicks}. A smart
     * one fires {@code suppressShots} shots a peek at where its enemy ducked away.
     */
    public record Peeking(double coverRadius, double reach, double shiftChance, double repositionChance, int seekTicks,
                          int suppressShots) { }

    /**
     * A bot's temperament stretches its waits and exposures by up to {@code temperament} of them, and chance adds or takes
     * up to {@code jitter} of each.
     */
    public record Timing(double temperament, double jitter) { }

    /**
     * A bot falling back from a pursuer it sees stops to fire {@code shots} at it with {@code chance} a second, as its
     * temperament has it, for {@code maxTicks} at most and once in {@code cooldownTicks}.
     */
    public record RetreatFire(double chance, int shots, int maxTicks, int cooldownTicks) { }

    /**
     * A smart bot walks in on a wounded or venting enemy within {@code pushRange} blocks and throws its explosives at one
     * that stayed in one spot for {@code campTicks}. One that sees an enemy within {@code repeekReach} blocks of where it
     * lost one reacts in {@code repeekReaction} of its usual time.
     */
    public record Smart(double pushRange, int campTicks, double repeekReach, double repeekReaction) { }

    /**
     * A profile's burst doubles for a target {@code close} blocks off or nearer and shrinks to its {@code farShare} from
     * {@code far} blocks.
     */
    public record Burst(double close, double far) {

        int shots(int profileShots, double farShare, double distance) {
            double share = Math.clamp((distance - close) / (far - close), 0, 1);
            return Math.max(1, (int) Math.round(profileShots * (2 - (2 - farShare) * share)));
        }
    }

    public record Squad(int fireteamSize, double switchMargin, double spacing, double stagger, double regroupDistance,
                        double catchUpDistance, double walkSpeed, double sprintSpeed, double boundDistance,
                        int boundTicks, int flankAfterTicks, double followRange, double reinforcePull,
                        double fallBackRange, int fallBackTicks, int standTicks, int idleTicks) { }

    public record Voice(boolean enabled, double range, float volume, int soldierCooldownTicks, int globalCooldownTicks) { }

    public record HurtSound(float volume, int cooldownTicks) { }

    public record Tuning(int reactionTicks, int shotTicks, double spread, int burstShots, int burstPauseTicks,
                         double trackingDegrees, double damageScale, boolean headshots, int settleTicks, double settleSpread,
                         double aimLead, double flickOvershoot, double burstFarShare, double ventCatch, boolean smart, double aimWobble,
                         int duckTicks, int peekTicks) { }

    public static BotConfig from(ConfigurationSection config, int capacity) {
        var profiles = new EnumMap<BotDifficulty, Tuning>(BotDifficulty.class);
        for (var difficulty : BotDifficulty.values()) {
            String key = "bots.profiles." + difficulty.key() + ".";
            profiles.put(difficulty, new Tuning(
                    Math.max(1, config.getInt(key + "reaction-ticks")),
                    Math.max(1, config.getInt(key + "shot-ticks")),
                    Math.clamp(config.getDouble(key + "aim-spread"), 0, 1),
                    Math.clamp(config.getInt(key + "burst-shots"), 0, 64),
                    Math.max(0, config.getInt(key + "burst-pause-ticks")),
                    Math.clamp(config.getDouble(key + "tracking-degrees"), 1, 180),
                    Math.clamp(config.getDouble(key + "damage-scale"), 0.05, 1),
                    config.getBoolean(key + "headshots"),
                    Math.clamp(config.getInt(key + "aim-settle-ticks"), 0, 200),
                    Math.clamp(config.getDouble(key + "aim-settle-spread"), 1, 5),
                    Math.clamp(config.getDouble(key + "aim-lead"), 0, 1),
                    Math.clamp(config.getDouble(key + "flick-overshoot"), 0, 0.5),
                    Math.clamp(config.getDouble(key + "burst-far-share"), 0.25, 2),
                    Math.clamp(config.getDouble(key + "vent-catch"), 0, 1),
                    config.getBoolean(key + "smart"),
                    Math.clamp(config.getDouble(key + "aim-wobble"), 0, 5),
                    Math.clamp(config.getInt(key + "duck-ticks"), 4, 200),
                    Math.clamp(config.getInt(key + "peek-ticks"), 4, 200)));
        }
        return new BotConfig(config.getBoolean("bots.enabled"),
                Math.clamp(config.getInt("bots.fill-per-team"), 1, capacity),
                Math.clamp(config.getDouble("bots.sight-range"), 4, 64),
                Math.clamp(config.getDouble("bots.vision-angle"), 30, 180),
                Math.clamp(config.getInt("bots.memory-ticks"), 0, 200),
                Math.clamp(config.getInt("bots.recheck-ticks"), 0, 400),
                Math.clamp(config.getDouble("bots.hearing-range"), 0, 64),
                Math.clamp(config.getDouble("bots.footstep-range"), 0, 32),
                Math.clamp(config.getInt("bots.alarm-ticks"), 20, 400),
                Math.clamp(config.getDouble("bots.idle-turn-degrees"), 1, 45),
                Math.clamp(config.getDouble("bots.step-height"), 0.6, 1),
                Math.clamp(config.getInt("bots.boundary-grace-ticks"), 1, 200),
                Math.max(0, config.getInt("bots.kill-points")),
                Math.max(1, config.getInt("bots.medic.heal-ticks")),
                Math.max(0, config.getDouble("bots.medic.heal-amount")),
                new Marksman(Math.clamp(config.getDouble("bots.marksman.sight-range"), 4, 128),
                        Math.clamp(config.getDouble("bots.marksman.aim-share"), 0, 1)),
                new Shaken(Math.clamp(config.getDouble("bots.shaken.hit-flinch"), 0, 1),
                        Math.clamp(config.getDouble("bots.shaken.near-miss"), 0, 1),
                        Math.clamp(config.getDouble("bots.shaken.max"), 0, 1),
                        Math.clamp(config.getInt("bots.shaken.fade-ticks"), 1, 200),
                        Math.clamp(config.getDouble("bots.shaken.spread"), 0, 5)),
                new Medic(Math.clamp(config.getInt("bots.medic.pursuit-ticks"), 20, 200),
                        Math.clamp(config.getInt("bots.medic.retry-ticks"), 20, 400)),
                new Cover(Math.clamp(config.getDouble("bots.cover.search-radius"), 3, 16),
                        Math.clamp(config.getInt("bots.cover.hold-ticks"), 20, 200),
                        Math.clamp(config.getInt("bots.cover.peek-ticks"), 20, 100)),
                new Peeking(Math.clamp(config.getDouble("bots.peeking.cover-radius"), 0, 16),
                        Math.clamp(config.getDouble("bots.peeking.reach"), 1, 6),
                        Math.clamp(config.getDouble("bots.peeking.shift-chance"), 0, 1),
                        Math.clamp(config.getDouble("bots.peeking.reposition-chance"), 0, 1),
                        Math.clamp(config.getInt("bots.peeking.seek-ticks"), 20, 400),
                        Math.clamp(config.getInt("bots.peeking.suppress-shots"), 0, 16)),
                new Burst(Math.clamp(config.getDouble("bots.burst.close"), 2, 32),
                        Math.clamp(config.getDouble("bots.burst.far"), Math.clamp(config.getDouble("bots.burst.close"), 2, 32) + 1, 96)),
                new Timing(Math.clamp(config.getDouble("bots.timing.temperament"), 0, 0.8),
                        Math.clamp(config.getDouble("bots.timing.jitter"), 0, 0.5)),
                new RetreatFire(Math.clamp(config.getDouble("bots.retreat-fire.chance"), 0, 0.5),
                        Math.clamp(config.getInt("bots.retreat-fire.shots"), 1, 8),
                        Math.clamp(config.getInt("bots.retreat-fire.max-ticks"), 10, 100),
                        Math.clamp(config.getInt("bots.retreat-fire.cooldown-ticks"), 20, 1200)),
                new Smart(Math.clamp(config.getDouble("bots.smart.push-range"), 0, 64),
                        Math.clamp(config.getInt("bots.smart.camp-ticks"), 20, 600),
                        Math.clamp(config.getDouble("bots.smart.repeek-reach"), 0, 8),
                        Math.clamp(config.getDouble("bots.smart.repeek-reaction"), 0, 1)),
                new Voice(config.getBoolean("bots.voice.enabled"),
                        Math.clamp(config.getDouble("bots.voice.range"), 4, 32),
                        (float) Math.clamp(config.getDouble("bots.voice.volume"), 0, 1),
                        Math.max(100, config.getInt("bots.voice.soldier-cooldown-ticks")),
                        Math.max(60, config.getInt("bots.voice.global-cooldown-ticks"))),
                new HurtSound((float) Math.clamp(config.getDouble("bots.hurt-sound.volume"), 0, 1),
                        Math.clamp(config.getInt("bots.hurt-sound.cooldown-ticks"), 1, 40)),
                new Squad(Math.clamp(config.getInt("bots.squad.fireteam-size"), 2, 4),
                        Math.clamp(config.getDouble("bots.squad.switch-margin"), 0, 100),
                        Math.clamp(config.getDouble("bots.squad.spacing"), 1.5, 8),
                        Math.clamp(config.getDouble("bots.squad.stagger"), 0, 6),
                        Math.clamp(config.getDouble("bots.squad.regroup-distance"), 4, 32),
                        Math.clamp(config.getDouble("bots.squad.catch-up-distance"),
                                Math.clamp(config.getDouble("bots.squad.regroup-distance"), 8, 32), 96),
                        Math.clamp(config.getDouble("bots.squad.walk-speed"), 0.5, 1.5),
                        Math.clamp(config.getDouble("bots.squad.sprint-speed"),
                                Math.clamp(config.getDouble("bots.squad.walk-speed"), 0.5, 1.5), 1.5),
                        Math.clamp(config.getDouble("bots.squad.bound-distance"), 3, 24),
                        Math.clamp(config.getInt("bots.squad.bound-ticks"), 20, 200),
                        Math.clamp(config.getInt("bots.squad.flank-after-ticks"), 40, 1200),
                        Math.clamp(config.getDouble("bots.squad.follow-range"), 0, 48),
                        Math.clamp(config.getDouble("bots.squad.reinforce-pull"), 0, 200),
                        Math.clamp(config.getDouble("bots.squad.fall-back-range"), 4, 32),
                        Math.clamp(config.getInt("bots.squad.fall-back-ticks"), 40, 600),
                        Math.clamp(config.getInt("bots.squad.stand-ticks"), 60, 1200),
                        Math.clamp(config.getInt("bots.squad.idle-ticks"), 20, 2400)),
                difficulty(BundledDefaults.strict(config).text("bots.difficulty")),
                Map.copyOf(profiles));
    }

    private static BotDifficulty difficulty(String name) {
        return BotDifficulty.named(name).orElseThrow(() -> new IllegalStateException(
                "config.yml: bots.difficulty must name a bot difficulty, not " + name));
    }

    public int needed(int humans) {
        return enabled ? Math.max(0, perTeam - humans) : 0;
    }
}

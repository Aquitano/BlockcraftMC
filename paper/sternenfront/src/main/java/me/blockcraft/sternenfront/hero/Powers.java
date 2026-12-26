package me.blockcraft.sternenfront.hero;

import me.blockcraft.api.scenery.FurnitureSolids;
import me.blockcraft.api.pack.PackModel;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.presentation.ScreenEffects;
import me.blockcraft.sternenfront.appearance.Displays;
import me.blockcraft.sternenfront.combat.BattleEffects;
import me.blockcraft.sternenfront.combat.CombatArc;
import me.blockcraft.sternenfront.combat.Stance;
import me.blockcraft.sternenfront.game.Blast;
import me.blockcraft.sternenfront.game.Faction;
import me.blockcraft.sternenfront.game.LineOfSight;
import me.blockcraft.sternenfront.game.SoundCue;
import me.blockcraft.sternenfront.game.SternenfrontGame;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Display;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import me.blockcraft.common.message.Language;
import me.blockcraft.api.settings.PaperLanguage;
import java.util.EnumMap;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Rockets and orbital strikes keep their damage credit after the hero falls; channels end with their hero. */
public final class Powers {

    private static final double SABER_REACH = 0.6;
    private static final double CATCH_DISTANCE = 1.5;
    private static final float SPIN_DEGREES = 45;
    /** How far up the model, from the hilt's origin, the middle of pommel to tip lies; the flat spin turns about it. */
    private static final float SPIN_CENTRE = 0.61f;
    /** Lays the blade flat with its middle on the display, so the display's yaw spins it like a disc. */
    private static final Transformation FLAT = new Transformation(new Vector3f(0, 0, -SPIN_CENTRE), new Quaternionf(),
            new Vector3f(1), new Quaternionf().rotationX((float) Math.PI / 2));
    private static final long THROW_TIMEOUT = 100;
    private static final int WHIRL_TICKS = 5;
    private static final float WHIRL_VOLUME = 0.7f;
    private static final double GRIP_AIM_MARGIN = 0.6;
    private static final int GRIP_LEVITATION_AMPLIFIER = 0;
    private static final int GRIP_SLOWNESS_AMPLIFIER = 3;
    private static final int RALLY_SPEED_AMPLIFIER = 0;
    private static final int RALLY_RESISTANCE_AMPLIFIER = 0;
    /** How long the off hand stays thrust forward after a push. */
    private static final int THRUST_TICKS = 6;
    private static final double WIND_UP_BACK = 0.4;
    private static final double JETPACK_SINK = -0.12;
    private static final double JETPACK_PUSH = 0.04;
    private static final double JETPACK_TOP_SPEED = 0.7;
    private static final int JETPACK_SOUND_TICKS = 8;
    private static final long FALL_SAFE_TICKS = 100;
    private static final double GRAPPLE_LIFT = 0.35;
    private static final double GRAPPLE_BASE_PULL = 0.4;
    private static final double GRAPPLE_PULL_PER_BLOCK = 0.12;
    private static final double BEACON_LIFT = 0.15;
    private static final double BEACON_THROW = 1.0;
    private static final long BEACON_LANDS_LATEST = 40;
    private static final int BLAST_GAP_TICKS = 3;
    private static final double BLAST_RADIUS = 3.5;
    private static final int BEAM_HEIGHT = 30;
    /** The beam is sent again this often, so a player who arrives late sees it, and each lasts past the next. */
    private static final int BEAM_RENEW_TICKS = 10;
    private static final int BEAM_OVERLAP_TICKS = 3;
    private static final Color BEAM_COLOUR = Color.fromRGB(0xFF2020);

    private record Flight(Player thrower, Faction faction, Hero hero, ItemDisplay display, Location position,
                          Vector heading, double out, boolean returning, Set<UUID> struck, long thrownAt) {

        Flight move(Location to, Vector heading, double out, boolean returning) {
            return new Flight(thrower, faction, hero, display, to, heading, out, returning, struck, thrownAt);
        }
    }

    private record Grip(Player gripper, LivingEntity victim, long endsAt, double perPulse) { }

    private record WindUp(Player hero, Faction faction, long releaseAt) { }

    private static final class Barrage {
        private final Player thrower;
        private final Faction faction;
        private final Item beacon;
        private final long thrownAt;
        private Location marked;
        private long markedAt;
        private List<Location> impacts = List.of();
        private final Map<Language, TextDisplay> warnings = new EnumMap<>(Language.class);
        private final Map<Player, Language> warningViewers = new IdentityHashMap<>();
        private long warnedSeconds = -1;

        private Barrage(Player thrower, Faction faction, Item beacon, long thrownAt) {
            this.thrower = thrower;
            this.faction = faction;
            this.beacon = beacon;
            this.thrownAt = thrownAt;
        }
    }

    private final SternenfrontGame game;
    private final HeroConfig config;
    private final Sabers sabers;
    private final WristRockets rockets;
    private final ForceLightning lightning;
    private final List<Flight> flights = new ArrayList<>();
    private final List<Grip> grips = new ArrayList<>();
    private final List<WindUp> windUps = new ArrayList<>();
    private final Map<UUID, Long> thrusts = new HashMap<>();
    private final Map<UUID, Long> jetpacks = new HashMap<>();
    private final List<Barrage> barrages = new ArrayList<>();

    public Powers(SternenfrontGame game, HeroConfig config, Sabers sabers) {
        this.game = game;
        this.config = config;
        this.sabers = sabers;
        rockets = new WristRockets(game, config.rocket());
        lightning = new ForceLightning(game, config.lightning());
    }

    /** Whether the ability took effect; one that found nothing to act on, such as a grip on nobody, costs no cooldown. */
    public boolean use(Player player, Faction faction, Hero hero, HeroAbility ability, long tick) {
        return switch (ability) {
            case FORCE_PUSH -> windUp(player, faction, tick);
            case SABER_THROW -> throwSaber(player, faction, hero, tick);
            case FORCE_GRIP -> grip(player, faction, tick);
            case FORCE_LIGHTNING -> lightning.use(player, faction, tick);
            case JETPACK -> jetpack(player, tick);
            case WRIST_ROCKET -> rockets.fire(player, faction);
            case GRAPPLE -> grapple(player, tick);
            case ORBITAL_STRIKE -> orbital(player, faction, tick);
            case RALLY -> rally(player, faction);
        };
    }

    /** Draws the off hand back; the push follows {@code wind-up-ticks} later, so enemies can see it coming. */
    private boolean windUp(Player player, Faction faction, long tick) {
        if (windUps.stream().anyMatch(each -> each.hero().equals(player))) {
            return false;
        }
        if (config.push().windUpTicks() == 0) {
            return push(player, faction, tick);
        }
        windUps.add(new WindUp(player, faction, tick + config.push().windUpTicks()));
        SoundCue.FORCE_PUSH_CHARGE.playOn(player, 1f, 1f, game::drawnAs);
        return true;
    }

    /** True once the wind-up released its push or was cut short. */
    private boolean gather(WindUp windUp, long tick) {
        var player = windUp.hero();
        if (!game.onField(player) || player.isInsideVehicle()
                || game.heroOf(player).filter(hero -> hero.abilities().contains(HeroAbility.FORCE_PUSH)).isEmpty()) {
            return true;
        }
        if (tick < windUp.releaseAt()) {
            var palm = BattleEffects.hand(player, true).subtract(player.getEyeLocation().getDirection().multiply(WIND_UP_BACK));
            game.effects().windUp(player, palm);
            return false;
        }
        push(player, windUp.faction(), tick);
        return true;
    }

    /** The off hand drawn back for a push, or thrown forward while a power holds or a push lands; empty otherwise. */
    public Optional<Stance.Still> gesture(Player player) {
        if (windUps.stream().anyMatch(windUp -> windUp.hero().equals(player))) {
            return Optional.of(Stance.Still.WIND_UP);
        }
        boolean casting = lightning.casting(player) || grips.stream().anyMatch(grip -> grip.gripper().equals(player))
                || thrusts.getOrDefault(player.getUniqueId(), Long.MIN_VALUE) > game.tick();
        return casting ? Optional.of(Stance.Still.CAST) : Optional.empty();
    }

    private boolean push(Player player, Faction faction, long tick) {
        thrusts.put(player.getUniqueId(), tick + THRUST_TICKS);
        var push = config.push();
        var eye = player.getEyeLocation();
        var facing = eye.getDirection();
        double halfAngle = Math.toRadians(push.angle() / 2);
        game.effects().push(eye, facing, push.range(), push.angle());
        SoundCue.FORCE_PUSH.play(eye, 1.5f);
        if (game.presentationConfig().effects()) {
            int effectTicks = game.presentationConfig().gameplay().forcePushTicks();
            if (effectTicks > 0) BlockcraftApi.get().visuals().accent(player, ScreenEffects.Atmosphere.FOCUS, effectTicks);
        }
        for (var target : game.targets()) {
            if (!target.getWorld().equals(player.getWorld())) {
                continue;
            }
            var toward = target.getLocation().add(0, target.getHeight() / 2, 0).toVector().subtract(eye.toVector());
            double distance = toward.length();
            if (distance == 0 || distance > push.range() || facing.angle(toward) > halfAngle
                    || !game.hittable(faction, target) || game.isProtected(target) || !LineOfSight.clear(eye, toward)) {
                continue;
            }
            if (game.strike(player, target, push.damage(), DamageType.MAGIC)) {
                game.bots().hit(target, false, tick);
            }
            target.setVelocity(toward.normalize().multiply(push.strength()).setY(push.up()));
        }
        return true;
    }

    /** Whether the ability can start at all, targets aside: a saber throw needs a lit blade that is not already flying. */
    public boolean ready(Player player, HeroAbility ability) {
        return ability != HeroAbility.SABER_THROW
                || Sabers.isLit(player.getInventory().getItem(0)) && flights.stream().noneMatch(flight -> flight.thrower().equals(player));
    }

    private boolean throwSaber(Player player, Faction faction, Hero hero, long tick) {
        if (!ready(player, HeroAbility.SABER_THROW)) {
            return false;
        }
        var eye = player.getEyeLocation();
        var heading = eye.getDirection();
        var start = eye.clone();
        start.setPitch(0);
        var blade = sabers.item(player, hero, true);
        var display = Displays.item(start, blade, spawned -> {
            spawned.setBrightness(Displays.LIT);
            spawned.setTeleportDuration(1);
            spawned.setTransformation(FLAT);
        });
        sabers.unlit(player, hero);
        SoundCue.SABER_THROW.playOn(display, 1.2f, 1f);
        flights.add(new Flight(player, faction, hero, display, start, heading, 0, false, new HashSet<>(), tick));
        return true;
    }

    private boolean grip(Player player, Faction faction, long tick) {
        var grip = config.grip();
        var eye = player.getEyeLocation();
        var facing = eye.getDirection();
        var wall = FurnitureSolids.rayTrace(eye, facing, grip.range());
        double reach = wall == null ? grip.range() : wall.getHitPosition().distance(eye.toVector());
        var hit = player.getWorld().rayTraceEntities(eye, facing, reach, GRIP_AIM_MARGIN,
                entity -> entity instanceof LivingEntity target && game.hittable(faction, target) && !game.isProtected(target));
        if (hit == null || !(hit.getHitEntity() instanceof LivingEntity victim)) {
            return false;
        }
        int ticks = grip.ticks();
        victim.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, ticks, GRIP_LEVITATION_AMPLIFIER, false, false, false));
        victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, GRIP_SLOWNESS_AMPLIFIER, false, false, false));
        SoundCue.FORCE_GRIP.play(victim.getLocation(), 1.2f);
        grips.removeIf(each -> each.victim().equals(victim));
        grips.add(new Grip(player, victim, tick + ticks, grip.damagePerPulse()));
        return true;
    }

    private boolean jetpack(Player player, long tick) {
        long until = tick + config.jetpack().seconds() * 20L;
        jetpacks.put(player.getUniqueId(), until);
        game.fighter(player).makeFallSafeUntil(until + FALL_SAFE_TICKS);
        SoundCue.JETPACK.play(player.getLocation(), 1f);
        return true;
    }

    private boolean grapple(Player player, long tick) {
        var grapple = config.grapple();
        var eye = player.getEyeLocation();
        var hit = FurnitureSolids.rayTrace(eye, eye.getDirection(), grapple.range());
        if (hit == null) {
            return false;
        }
        var anchor = hit.getHitPosition();
        var line = anchor.clone().subtract(eye.toVector());
        double distance = line.length();
        game.effects().grapple(player, anchor.toLocation(player.getWorld()));
        var pull = anchor.clone().subtract(player.getLocation().toVector()).normalize()
                .multiply(Math.min(grapple.speed(), GRAPPLE_BASE_PULL + distance * GRAPPLE_PULL_PER_BLOCK));
        player.setVelocity(pull.setY(Math.max(pull.getY(), 0) + GRAPPLE_LIFT));
        game.fighter(player).makeFallSafeUntil(tick + FALL_SAFE_TICKS);
        SoundCue.GRAPPLE.play(eye, 1f);
        return true;
    }

    /** Throws the orbital beacon; where it lands, a beam marks the spot, and the barrage follows. */
    public boolean orbital(Player player, Faction faction, long tick) {
        var eye = player.getEyeLocation();
        var stack = PackModel.STERNENFRONT_ORBITAL_BEACON.item().build();
        stack.editMeta(meta -> meta.setMaxStackSize(1));
        var beacon = player.getWorld().dropItem(eye, stack, dropped -> {
            dropped.setPersistent(false);
            dropped.setCanPlayerPickup(false);
            dropped.setCanMobPickup(false);
            dropped.setWillAge(false);
            dropped.setVelocity(eye.getDirection().multiply(BEACON_THROW).add(new Vector(0, BEACON_LIFT, 0)));
        });
        barrages.add(new Barrage(player, faction, beacon, tick));
        return true;
    }

    private boolean rally(Player player, Faction faction) {
        var rally = config.rally();
        game.effects().rally(player.getLocation(), faction, rally.radius());
        int ticks = rally.seconds() * 20;
        for (var ally : game.combatants()) {
            if (ally.getWorld().equals(player.getWorld())
                    && ally.getLocation().distanceSquared(player.getLocation()) <= rally.radius() * rally.radius()
                    && game.onField(ally) && game.factionOf(ally).filter(faction::equals).isPresent()) {
                ally.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, RALLY_SPEED_AMPLIFIER, false, false, false));
                ally.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, RALLY_RESISTANCE_AMPLIFIER, false, false, false));
                ally.getWorld().spawnParticle(Particle.DUST, ally.getLocation().add(0, 1, 0), 8, .3, .5, .3, 0,
                        new Particle.DustOptions(faction.bolt(), 1.2f), true);
            }
        }
        SoundCue.RALLY.play(player.getLocation(), 2f);
        return true;
    }

    public void tick(long tick) {
        rockets.tick();
        lightning.tick(tick);
        for (var windUp : List.copyOf(windUps)) {
            if (gather(windUp, tick)) {
                windUps.remove(windUp);
            }
        }
        thrusts.values().removeIf(until -> until <= tick);
        var airborne = List.copyOf(flights);
        flights.clear();
        for (var flight : airborne) {
            var next = fly(flight, tick);
            if (next != null) {
                flights.add(next);
            }
        }
        for (var grip : List.copyOf(grips)) {
            if (grips.contains(grip) && hold(grip, tick)) {
                grips.remove(grip);
            }
        }
        jetpacks.entrySet().removeIf(entry -> thrust(entry.getKey(), entry.getValue(), tick));
        barrages.removeIf(barrage -> rain(barrage, tick));
    }

    /** One tick of a thrown saber; null once it is back in its hero's hand or gone. */
    private Flight fly(Flight flight, long tick) {
        var thrower = flight.thrower();
        boolean holder = game.onField(thrower) && game.heroOf(thrower).filter(flight.hero()::equals).isPresent();
        if (!holder || tick - flight.thrownAt() > THROW_TIMEOUT
                || !thrower.getWorld().equals(flight.position().getWorld())) {
            flight.display().remove();
            if (holder) {
                sabers.relight(thrower, flight.hero());
            }
            return null;
        }
        var speed = config.saberThrow().speed();
        var position = flight.position();
        var heading = flight.heading();
        boolean returning = flight.returning();
        if (returning) {
            var home = thrower.getEyeLocation();
            if (home.distanceSquared(position) <= CATCH_DISTANCE * CATCH_DISTANCE) {
                flight.display().remove();
                sabers.relight(thrower, flight.hero());
                return null;
            }
            heading = home.toVector().subtract(position.toVector()).normalize();
            speed = Math.min(speed, home.distance(position));
        } else {
            speed = Math.min(speed, config.saberThrow().range() - flight.out());
            if (speed <= 0) {
                return flight.move(position, heading, flight.out(), true);
            }
        }
        var wall = FurnitureSolids.rayTrace(position, heading, speed);
        double travelled = wall == null ? speed : Math.max(0, wall.getHitPosition().distance(position.toVector()) - 0.01);
        var next = position.clone().add(heading.clone().multiply(travelled));
        next.setYaw(flight.display().getLocation().getYaw() + SPIN_DEGREES);
        flight.display().teleport(next);
        if ((tick - flight.thrownAt()) % WHIRL_TICKS == 0) {
            SoundCue.SABER_WHIRL.playOn(flight.display(), WHIRL_VOLUME, 1f);
        }
        game.effects().saberTrail(position, next, sabers.colour(thrower, flight.hero()), thrower);
        for (var target : game.targets()) {
            if (!target.getWorld().equals(position.getWorld()) || !game.hittable(flight.faction(), target)
                    || flight.struck().contains(target.getUniqueId())
                    || !CombatArc.sweeps(position.toVector(), next.toVector(), target.getBoundingBox(), SABER_REACH)) {
                continue;
            }
            var toward = target.getLocation().add(0, target.getHeight() / 2, 0).toVector().subtract(position.toVector());
            if (LineOfSight.clear(position, toward)) {
                flight.struck().add(target.getUniqueId());
                if (game.strike(thrower, target, config.saberThrow().damage(), DamageType.TRIDENT)) {
                    SoundCue.SABER_HIT.play(next, 0.8f);
                    game.bots().hit(target, false, tick);
                }
            }
        }
        if (wall != null && returning) {
            flight.display().remove();
            sabers.relight(thrower, flight.hero());
            return null;
        }
        if (wall != null) {
            game.effects().saberStrike(thrower, wall, heading, sabers.colour(thrower, flight.hero()));
        }
        return flight.move(next, heading, flight.out() + travelled, returning || wall != null);
    }

    private static void letGo(LivingEntity victim) {
        victim.removePotionEffect(PotionEffectType.LEVITATION);
        victim.removePotionEffect(PotionEffectType.SLOWNESS);
    }

    /** True once the grip let go. */
    private boolean hold(Grip grip, long tick) {
        var victim = grip.victim();
        boolean holding = tick < grip.endsAt() && game.onField(grip.gripper()) && victim.isValid()
                && game.factionOf(grip.gripper()).filter(faction -> game.hittable(faction, victim)).isPresent();
        if (!holding) {
            letGo(victim);
            return true;
        }
        game.effects().grip(grip.gripper(), victim, tick);
        if (config.grip().pulsesWith(grip.endsAt() - tick)) {
            game.strike(grip.gripper(), victim, grip.perPulse(), DamageType.MAGIC);
        }
        return false;
    }

    /** One tick of thrust: up while jump is held, a slow sink otherwise; true once the fuel ran out. */
    private boolean thrust(UUID id, long until, long tick) {
        var player = Bukkit.getPlayer(id);
        if (player == null || tick >= until || !game.onField(player)) {
            return true;
        }
        var input = player.getCurrentInput();
        var velocity = player.getVelocity();
        velocity.setY(input.isJump() ? config.jetpack().thrust() : Math.max(velocity.getY(), JETPACK_SINK));
        if (input.isForward()) {
            var facing = player.getLocation().getDirection().setY(0);
            if (facing.lengthSquared() > 0) {
                velocity.add(facing.normalize().multiply(JETPACK_PUSH));
            }
        }
        var horizontal = new Vector(velocity.getX(), 0, velocity.getZ());
        if (horizontal.length() > JETPACK_TOP_SPEED) {
            horizontal.normalize().multiply(JETPACK_TOP_SPEED);
            velocity.setX(horizontal.getX()).setZ(horizontal.getZ());
        }
        player.setVelocity(velocity);
        var feet = player.getLocation();
        game.effects().exhaust(player);
        if (tick % JETPACK_SOUND_TICKS == 0) {
            SoundCue.JETPACK.play(feet, 0.6f);
        }
        return false;
    }

    /** True once the last blast fell, or the beacon vanished before it marked a spot. */
    private boolean rain(Barrage barrage, long tick) {
        var orbital = config.orbital();
        if (barrage.marked == null) {
            var beacon = barrage.beacon;
            if (!beacon.isValid()) {
                return true;
            }
            if (beacon.isOnGround() || tick - barrage.thrownAt >= BEACON_LANDS_LATEST) {
                barrage.marked = beacon.getLocation();
                barrage.markedAt = tick;
                barrage.impacts = BlastPattern.plan(orbital.blasts(), orbital.radius(), ThreadLocalRandom.current()).stream()
                        .map(impact -> barrage.marked.clone().add(impact.x(), 0.5, impact.z())).toList();
                for (var language : Language.values()) {
                    barrage.warnings.put(language, barrage.marked.getWorld().spawn(barrage.marked.clone().add(0, 3, 0), TextDisplay.class, label -> {
                        label.setVisibleByDefault(false);
                        label.setPersistent(false);
                        label.setBillboard(Display.Billboard.CENTER);
                        label.setSeeThrough(false);
                        label.setBrightness(Displays.LIT);
                        label.setShadowed(true);
                    }));
                }
                SoundCue.ORBITAL_INCOMING.play(barrage.marked, 3f);
            }
            return false;
        }
        var at = barrage.marked;
        long since = tick - barrage.markedAt;
        if (since < orbital.delayTicks()) {
            long seconds = (orbital.delayTicks() - since + 19) / 20;
            if (seconds != barrage.warnedSeconds) {
                barrage.warnedSeconds = seconds;
                barrage.warnings.forEach((language, warning) -> {
                    var localized = game.messages().forLanguage(language);
                    warning.text(localized.get("combat.orbital-warning",
                            Placeholder.styling("tint", barrage.faction.text()),
                            Placeholder.component("faction", localized.get("faction." + barrage.faction.key() + ".name")),
                            Formatter.number("seconds", seconds)));
                });
            }
            for (var viewer : at.getWorld().getPlayers()) {
                var language = PaperLanguage.of(viewer);
                var previous = barrage.warningViewers.put(viewer, language);
                if (previous != language) {
                    if (previous != null) viewer.hideEntity(game.plugin(), barrage.warnings.get(previous));
                    viewer.showEntity(game.plugin(), barrage.warnings.get(language));
                }
            }
            if (since % 5 == 0) {
                var dust = new Particle.DustOptions(BEAM_COLOUR, 1.4f);
                for (var impact : barrage.impacts) {
                    for (int step = 0; step < 24; step++) {
                        double angle = step * Math.PI * 2 / 24;
                        var point = impact.clone().add(Math.cos(angle) * BLAST_RADIUS, -0.35, Math.sin(angle) * BLAST_RADIUS);
                        at.getWorld().spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, dust);
                    }
                }
            }
            // The tick that marks the spot returns early, so the first one counted here is 1.
            if ((since - 1) % BEAM_RENEW_TICKS == 0) {
                game.link().beacon(at, BEAM_HEIGHT, BEAM_COLOUR, BEAM_RENEW_TICKS + BEAM_OVERLAP_TICKS);
            }
            return false;
        }
        long blast = since - orbital.delayTicks();
        barrage.warnings.values().forEach(TextDisplay::remove);
        barrage.warnings.clear();
        if (blast % BLAST_GAP_TICKS == 0 && blast / BLAST_GAP_TICKS < orbital.blasts()) {
            blast(barrage, barrage.impacts.get((int) (blast / BLAST_GAP_TICKS)));
        }
        if (blast / BLAST_GAP_TICKS >= orbital.blasts() - 1) {
            barrage.beacon.remove();
            return true;
        }
        return false;
    }

    private void blast(Barrage barrage, Location at) {
        game.effects().explosion(at, barrage.faction, BLAST_RADIUS);
        at.getWorld().spawnParticle(Particle.FLAME, at, 20, 1, 0.5, 1, 0.05, null, true);
        SoundCue.ORBITAL_IMPACT.play(at, 2.5f);
        game.blastAround(at, new Blast(barrage.thrower, barrage.faction, BLAST_RADIUS, config.orbital().damage(), false), (target, away) -> { });
    }

    /** The hero fell or left. Channels end; rockets and barrages already launched finish their flight. */
    public void forget(Player player) {
        lightning.forget(player);
        jetpacks.remove(player.getUniqueId());
        windUps.removeIf(windUp -> windUp.hero().equals(player));
        thrusts.remove(player.getUniqueId());
        grips.removeIf(grip -> {
            boolean theirs = grip.gripper().equals(player) || grip.victim().equals(player);
            if (theirs) {
                letGo(grip.victim());
            }
            return theirs;
        });
        flights.removeIf(flight -> {
            boolean theirs = flight.thrower().equals(player);
            if (theirs) {
                flight.display().remove();
            }
            return theirs;
        });
    }

    public void clear() {
        rockets.clear();
        lightning.clear();
        windUps.clear();
        thrusts.clear();
        flights.forEach(flight -> flight.display().remove());
        flights.clear();
        grips.forEach(grip -> letGo(grip.victim()));
        grips.clear();
        jetpacks.clear();
        barrages.forEach(barrage -> {
            barrage.beacon.remove();
            barrage.warnings.values().forEach(TextDisplay::remove);
        });
        barrages.clear();
    }
}

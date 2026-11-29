package me.blockcraft.zombies.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.common.message.Messages;
import me.blockcraft.zombies.arena.ArenaMap;
import me.blockcraft.zombies.arena.QuestSpots;
import me.blockcraft.zombies.game.boss.BossFight;
import me.blockcraft.zombies.game.boss.BossHost;
import me.blockcraft.zombies.game.boss.BossSpec;
import me.blockcraft.zombies.game.boss.Move;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/** Runs a {@link BossFight} for every enemy whose kind has a moveset under {@code bosses} in config.yml. */
final class Bosses implements Ability, BossHost {

    private final ZombiesGame game;
    private final Enemies enemies;
    private final Map<Enemies.Enemy, BossFight> fights = new LinkedHashMap<>();
    private final Set<String> explained = new HashSet<>();
    private Map<EnemyKind, BossSpec> specs;

    Bosses(ZombiesGame game, Enemies enemies, Map<EnemyKind, BossSpec> specs) {
        this.game = game;
        this.enemies = enemies;
        check(specs);
        this.specs = specs;
    }

    /** The next fight of each kind follows {@code fresh}; fights already running keep theirs. */
    void reload(Map<EnemyKind, BossSpec> fresh) {
        if (!fresh.keySet().equals(specs.keySet())) {
            throw new IllegalStateException("config.yml: bosses must keep the kinds " + specs.keySet() + " until a restart");
        }
        check(fresh);
        specs = Map.copyOf(fresh);
    }

    Map<EnemyKind, BossSpec> specs() {
        return specs;
    }

    /**
     * A boss's health from its kind's {@code base}: with team health, by the team's size and the run's rules alone;
     * otherwise by the wave's plan and every extra player, as the Inferno grows.
     */
    double health(EnemyKind kind, double base, WavePlan plan) {
        var spec = specs.get(kind);
        return spec.teamHealth().isEmpty()
                ? base * plan.healthMultiplier() * (1 + (game.teamSize() - 1) * game.config().waves().extraPlayer())
                : base * spec.teamFactor(game.teamSize()) * game.rules().health();
    }

    Optional<BossFight> fight(Mob mob) {
        return Optional.ofNullable(enemies.enemy(mob)).map(fights::get);
    }

    List<BossFight> fights() {
        return List.copyOf(fights.values());
    }

    boolean grips(Player player) {
        return fights.values().stream().anyMatch(fight -> fight.holds(player));
    }

    /** Pops the nearest orb of any boss that a shot meets within {@code reach}; how far along it was. */
    OptionalDouble intercept(Vector eye, Vector direction, double reach) {
        BossFight nearest = null;
        double distance = reach;
        for (var fight : fights.values()) {
            var hit = fight.orbAlong(eye, direction, distance);
            if (hit.isPresent()) {
                distance = hit.getAsDouble();
                nearest = fight;
            }
        }
        return nearest == null ? OptionalDouble.empty() : nearest.intercept(eye, direction, reach);
    }

    /** With team health its moves deal shares of its kind's damage times the run's rules, not grown by the wave. */
    @Override
    public void spawned(Enemies.Enemy enemy) {
        var mob = enemy.mob;
        var spec = specs.get(enemy.kind);
        var resistance = mob.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (resistance != null) {
            resistance.setBaseValue(1);
        }
        double damage = spec.teamHealth().isEmpty() ? enemies.damage(enemy) : game.config().enemies().get(enemy.kind).damage() * game.rules().damage();
        fights.put(enemy, new BossFight(this, mob, enemy.kind.key(), spec, mob.getHealth() * enemy.toughness, damage, game.tickNumber()));
    }

    @Override
    public boolean holds(Enemies.Enemy enemy) {
        var fight = fights.get(enemy);
        return fight != null && fight.busy(game.tickNumber());
    }

    /** A boss walks where its fight sends it, never after vanilla's bite, and counts as chasing only while it walks. */
    @Override
    public boolean hunt(Enemies.Enemy enemy, Player target, int tick, boolean navigate, boolean useAbility) {
        var fight = fights.get(enemy);
        if (fight == null) {
            return false;
        }
        enemy.chasing = fight.walking();
        return true;
    }

    @Override
    public void tick(int tick) {
        boolean anyone = !game.fighters().isEmpty();
        for (var entry : List.copyOf(fights.entrySet())) {
            if (!entry.getKey().mob.isValid()) {
                fights.remove(entry.getKey());
                entry.getValue().end();
                continue;
            }
            entry.getValue().tick(tick, anyone && entry.getKey().breached);
        }
    }

    @Override
    public double shot(Enemies.Enemy enemy, Blow blow) {
        var fight = fights.get(enemy);
        return fight == null ? blow.damage() : fight.shot(blow, game.tickNumber());
    }

    @Override
    public void died(Enemies.Enemy enemy) {
        var fight = fights.remove(enemy);
        if (fight != null) {
            fight.defeated();
        }
    }

    @Override
    public void clear() {
        fights.values().forEach(BossFight::end);
        fights.clear();
    }

    @Override
    public List<Player> fighters() {
        return game.fighters();
    }

    @Override
    public boolean fighting(Player player) {
        return game.fighting(player);
    }

    @Override
    public int teamSize() {
        return game.teamSize();
    }

    @Override
    public boolean open(Location at) {
        return game.arena().enterable(at);
    }

    @Override
    public boolean within(Mob boss, Location player) {
        var own = area(boss);
        return own.isPresent() && own.equals(game.arena().roomAt(player.clone().add(0, 0.5, 0)));
    }

    /**
     * The room a boss fights in: the open room it stands in; else, for Exemplar 7 still in its chamber, the quest's
     * arena; else, in a doorway, the open side the nearest fighter is on; else, in a window's bay, the room the window
     * serves.
     */
    private Optional<ArenaMap.Room> area(Mob boss) {
        var arena = game.arena();
        var at = boss.getLocation().add(0, 0.5, 0);
        var standing = arena.roomAt(at).filter(room -> arena.unlocked(room.id()));
        if (standing.isPresent()) {
            return standing;
        }
        var enemy = enemies.enemy(boss);
        var quest = enemy != null && enemy.kind == EnemyKind.EXEMPLAR7
                ? arena.quest().flatMap(spots -> arena.roomAt(spots.arenaCenter().clone().add(0, 0.5, 0)))
                : Optional.<ArenaMap.Room>empty();
        return quest.or(() -> arena.doors().stream().filter(door -> door.box().contains(at)).findFirst().flatMap(door -> {
            var sides = arena.rooms().stream().filter(room -> door.rooms().contains(room.id()) && arena.unlocked(room.id())).toList();
            return game.fighters().stream().filter(player -> player.getWorld().equals(at.getWorld()))
                    .sorted(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(at)))
                    .map(player -> arena.roomAt(player.getLocation().add(0, 0.5, 0))).flatMap(Optional::stream)
                    .filter(sides::contains).findFirst().or(() -> sides.stream().findFirst());
        })).or(() -> arena.windows().stream().filter(window -> window.bay().map(bay -> bay.contains(at)).orElse(false)).findFirst()
                .flatMap(window -> arena.rooms().stream().filter(room -> room.id().equals(window.room())).findFirst()));
    }

    @Override
    public void walk(Mob boss, Location goal, double speed) {
        var enemy = enemies.enemy(boss);
        if (enemy != null) {
            enemies.approach(enemy, goal, Optional.empty(), speed);
        }
    }

    @Override
    public double height(Mob mob) {
        return enemies.bounds(mob).getHeight();
    }

    /**
     * Where a stuck boss goes back to: the open floor nearest the centre of the quest's arena when it fights there, or
     * of its room, else nearest the closest fighter in that room.
     */
    Optional<Location> home(Enemies.Enemy enemy) {
        var fight = fights.get(enemy);
        if (fight == null) {
            return Optional.empty();
        }
        var here = enemy.mob.getLocation();
        var arena = game.arena();
        var centre = area(enemy.mob).map(room -> arena.quest().map(QuestSpots::arenaCenter).filter(middle -> room.bounds().contains(middle))
                .orElseGet(() -> new Location(here.getWorld(), (room.bounds().minX() + room.bounds().maxX() + 1) / 2.0, here.getY(),
                        (room.bounds().minZ() + room.bounds().maxZ() + 1) / 2.0)));
        return centre.flatMap(middle -> fight.nearestFit(middle.toVector()))
                .or(() -> game.fighters().stream().filter(player -> player.getWorld().equals(here.getWorld()) && within(enemy.mob, player.getLocation()))
                        .min(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(here)))
                        .flatMap(player -> fight.nearestFit(player.getLocation().toVector())))
                .map(spot -> spot.toLocation(here.getWorld(), here.getYaw(), here.getPitch()));
    }

    @Override
    public void play(Mob mob, String clip, double speed) {
        var enemy = enemies.enemy(mob);
        if (enemy != null) {
            enemies.play(enemy, clip, speed);
        }
    }

    @Override
    public void loop(Mob mob, String clip, int lerp) {
        var enemy = enemies.enemy(mob);
        if (enemy != null) {
            enemies.loop(enemy, clip, lerp);
        }
    }

    @Override
    public void stop(Mob mob, String clip) {
        var enemy = enemies.enemy(mob);
        if (enemy != null) {
            enemies.stop(enemy, clip);
        }
    }

    /** The adds come in through the windows of the boss's room, or through any when its room has none. */
    @Override
    public void summon(EnemyKind kind, int count, Location near) {
        var open = game.arena().activeWindows();
        var room = game.arena().roomAt(near).map(ArenaMap.Room::id);
        var close = open.stream().filter(window -> room.filter(window.room()::equals).isPresent()).toList();
        var windows = close.isEmpty() ? open : close;
        for (int add = 0; add < count && !windows.isEmpty(); add++) {
            var window = windows.get(ThreadLocalRandom.current().nextInt(windows.size()));
            enemies.summon(kind, window, window.spawn(), false);
        }
    }

    /** Each add still names a window, which only matters for one that has not come in yet. */
    @Override
    public void summonAt(EnemyKind kind, int count, Location at) {
        var windows = game.arena().activeWindows();
        for (int add = 0; add < count && !windows.isEmpty(); add++) {
            enemies.summon(kind, windows.getFirst(), at, true);
        }
    }

    @Override
    public boolean reloading(Player player, int ticks) {
        var survivor = game.survivor(player);
        int now = game.tickNumber();
        return survivor != null && survivor.weapons().values().stream().anyMatch(ammo -> ammo.reloading() && now - ammo.reloadFrom() <= ticks);
    }

    @Override
    public void heal(Player player, double share) {
        var max = player.getAttribute(Attribute.MAX_HEALTH);
        if (max != null && game.fighting(player)) {
            player.setHealth(Math.min(max.getValue(), player.getHealth() + share * max.getValue()));
        }
    }

    @Override
    public Messages messages() {
        return game.messages();
    }

    @Override
    public void broadcast(String key, TagResolver... tags) {
        game.broadcast(key, tags);
    }

    @Override
    public void announce(String key) {
        game.announce(key, Sounds.CORE_ALARM);
    }

    @Override
    public void status(Player player, Component text) {
        game.status(player, text);
    }

    @Override
    public void feedback(Player player, Component text) {
        BlockcraftApi.get().notifications().feedback(player, text);
    }

    @Override
    public void hint(String key) {
        if (explained.add(key)) {
            game.broadcast(key);
        }
    }

    @Override
    public void trace(Supplier<String> line) {
        var viewers = game.debug().tracers();
        if (viewers.isEmpty()) {
            return;
        }
        var text = Component.text(line.get(), NamedTextColor.GRAY);
        viewers.forEach(viewer -> viewer.sendMessage(text));
    }

    /** An orb's item is checked here rather than with the config, since telling items from blocks needs the server's registries. */
    private static void check(Map<EnemyKind, BossSpec> specs) {
        specs.forEach((kind, spec) -> spec.moves().values().forEach(move -> {
            if (move.shape() instanceof Move.Shape.Projectile projectile && !projectile.item().isItem()) {
                throw new IllegalStateException("config.yml: bosses." + kind.key() + ".moves." + move.id() + ".item must be an item, not " + projectile.item());
            }
        }));
    }
}

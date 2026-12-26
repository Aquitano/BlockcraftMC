package me.blockcraft.zombies.game;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.game.GameSidebar;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.common.shop.UnlockRewards;
import me.blockcraft.zombies.arena.QuestSpots;
import me.blockcraft.zombies.config.ZombiesConfig;
import me.blockcraft.zombies.game.boss.BossFight;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The secret of Silo 7: the first power start plays Dr. Winter's recording, the team finds three parts for the freight
 * lift in the workshop and repairs it at its lever, and the lift leaves once every fighter on their feet stands on its
 * platform. Halfway down Exemplar 7 breaks through its wall and charges the gallery stairs down, the tunnel caves in
 * behind the riders, and the silo floor is their arena. The run waits for the fight, and killing it wins.
 */
final class ChamberQuest {

    static final String SECRET = "zombies.secret.exemplar7";
    private static final double FRONT_CLEARANCE = 1.5;
    private static final String RADIO = "blockcraft:zombies.radio.winter.";
    /** Exemplar 7's opening move: a charge out of its chamber, which the arena aims across the silo into the stairs. */
    private static final String BREACH = "breach";
    private static final int CHECK_TICKS = 5;
    private static final int SPIN_TICKS = 10;
    private static final int SPIN_TURN_TICKS = 120;
    private static final int RUMBLE_TICKS = 40;
    private static final int MARK_TICKS = 3;
    private static final int DUST_TICKS = 8;
    private static final int CAVE_IN_STAGES = 3;
    private static final int CAVE_IN_TICKS = 6;
    /** Past the breach's wind-up and longest run: the stairs come down by then even if its end went unheard. */
    private static final int STAIRS_LATEST = 100;
    private static final double HALFWAY = 0.5;
    private static final float PART_SCALE = 0.6f;
    private static final float MARK_GROWTH = 0.02f;
    private static final double RIDE_HEIGHT = 1.5;
    private static final double DEBUG_RIDE_RADIUS = 8;
    private static final double DEBUG_SPREAD = 2;
    private static final Color MARK = Color.fromRGB(0xFFD24A);
    private static final Display.Brightness LIT = new Display.Brightness(15, 15);
    private static final Title.Times TITLE_TIMES = Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(600));

    private record Shown(QuestPart part, ItemDisplay display) { }

    private final ZombiesGame game;
    private final QuestSpots spots;
    private final ZombiesConfig.Quest config;
    private final Logger log;
    private final UnlockRewards rewards = new UnlockRewards(BlockcraftApi.get().database());
    private final QuestProgress progress = new QuestProgress();
    private final List<Shown> shown = new ArrayList<>();
    private final List<BlockDisplay> marker = new ArrayList<>();
    private final Location controls;
    private final Location wall;
    private final BossFight.Listener listener = new BossFight.Listener() {
        @Override
        public void defeated() {
            victory();
        }

        @Override
        public void scripted(String move, Location at) {
            bringDownStairs(at, game.tickNumber());
        }

        @Override
        public void phase(int phase) {
            bringBack();
        }
    };
    private UUID repairer;
    private int repairTicks;
    private Boarding boarding;
    private Optional<Boarding.State> boarded = Optional.empty();
    private boolean radioed;
    private Optional<LiftRide> ride = Optional.empty();
    private int arrivedAt = -1;
    private int brokeOutAt = -1;
    private int breakoutAt;
    private Optional<BossFight> fight = Optional.empty();
    private Optional<Collapse> stairs = Optional.empty();
    private Optional<Collapse> tunnel = Optional.empty();
    private Optional<Collapse> chamber = Optional.empty();

    ChamberQuest(ZombiesGame game, QuestSpots spots, ZombiesConfig.Quest config, Logger log) {
        this.game = game;
        this.spots = spots;
        this.config = config;
        this.log = log;
        this.controls = spots.lift().controls().toBlockLocation().add(0.5, 0, 0.5);
        var box = spots.wall();
        this.wall = new Location(controls.getWorld(), (box.minX() + box.maxX() + 1) / 2.0, (box.minY() + box.maxY() + 1) / 2.0,
                (box.minZ() + box.maxZ() + 1) / 2.0);
    }

    /** Telling items and blocks apart needs the server's registries, so the config's parts and rubble are checked here. */
    static void check(ZombiesConfig.Quest config) {
        config.items().forEach((part, item) -> {
            if (!item.isItem()) {
                throw new IllegalStateException("config.yml: quest.items." + part.key() + " must be an item, not " + item);
            }
        });
        config.rubble().forEach(block -> {
            if (!block.isBlock()) {
                throw new IllegalStateException("config.yml: quest.rubble must name blocks, not " + block);
            }
        });
    }

    /** The power ran for the first time: Dr. Winter's recording plays and the parts appear. */
    void hook() {
        if (!progress.hook()) {
            return;
        }
        game.fighters().forEach(player -> player.playSound(player, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.MASTER, 0.8f, 0.5f));
        radio("hook");
        var parts = QuestPart.values();
        var drawn = spots.draw(parts.length, ThreadLocalRandom.current());
        for (int index = 0; index < drawn.size(); index++) {
            var part = parts[index];
            var display = drawn.get(index).location().getWorld().spawn(drawn.get(index).location(), ItemDisplay.class, spawned -> {
                spawned.setItemStack(ItemStack.of(config.items().get(part)));
                spawned.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                spawned.setTransformation(pose(spin(game.tickNumber())));
                spawned.setBrightness(LIT);
                spawned.setGlowing(true);
                spawned.setPersistent(false);
            });
            shown.add(new Shown(part, display));
        }
        if (drawn.size() < parts.length) {
            log.warn("The arena's quest has {} part spots for {} parts; the lift cannot be repaired", drawn.size(), parts.length);
        }
        game.refreshSidebar();
    }

    void tick(int tick) {
        if (tick % SPIN_TICKS == 0) {
            for (var each : shown) {
                each.display().setInterpolationDelay(0);
                each.display().setInterpolationDuration(SPIN_TICKS);
                each.display().setTransformation(pose(spin(tick + SPIN_TICKS)));
                var at = each.display().getLocation();
                at.getWorld().spawnParticle(Particle.END_ROD, at, 1, 0.25, 0.25, 0.25, 0.005);
            }
        }
        if (!marker.isEmpty() && tick % MARK_TICKS == 0) {
            var random = ThreadLocalRandom.current();
            controls.getWorld().spawnParticle(Particle.END_ROD, controls.clone().add(0, random.nextDouble(1.4, 5), 0), 0, 0, 1, 0, 0.04, null, true);
        }
        switch (progress.step()) {
            case SEARCH -> search(tick);
            case REPAIR -> repair(tick);
            case BOARDING -> {
                if (tick % CHECK_TICKS == 0) {
                    board(tick);
                }
            }
            case AWAKENING -> awaken(tick);
            case FIGHT -> rearm(tick);
            case DORMANT, READY, DESCENT, DONE -> { }
        }
        ride(tick);
        collapse(tick);
    }

    QuestProgress.Step step() {
        return progress.step();
    }

    /**
     * Plays every step before {@code target} as it would end, with {@code caller} as the one who did it; the ride takes
     * whoever stands on the platform or near the caller, put onto it, at once. Returns the step it got to.
     */
    QuestProgress.Step skipTo(QuestProgress.Step target, Player caller) {
        while (progress.step().compareTo(target) < 0) {
            var before = progress.step();
            int tick = game.tickNumber();
            switch (before) {
                case DORMANT -> hook();
                case SEARCH -> List.copyOf(shown).forEach(each -> take(each, caller));
                case REPAIR -> repaired(caller);
                case READY -> call(caller);
                case BOARDING -> depart(debugRiders(caller), tick);
                case DESCENT, AWAKENING -> breakOut(tick);
                case FIGHT, DONE -> { }
            }
            if (progress.step() == before) {
                break;
            }
        }
        return progress.step();
    }

    /** One line on where the quest stands, for /zdebug. */
    String status() {
        int now = game.tickNumber();
        var line = new StringBuilder(switch (progress.step()) {
            case SEARCH -> "search, parts " + progress.found() + "/" + QuestPart.values().length;
            case BOARDING -> "boarding, " + boarded.map(state -> state.aboard() + "/" + state.needed() + " on the platform"
                    + (state.counting() ? ", leaves in " + seconds(state) + " s" : "")).orElse("the lift is called");
            case AWAKENING -> "awakening, breakout in " + Math.max(0, breakoutAt - now) / 20 + " s";
            default -> progress.step().key();
        });
        ride.ifPresent(running -> line.append(", the lift arrives in ").append(Math.max(0, running.arrivesAt() - now) / 20).append(" s"));
        if (brokeOutAt >= 0) {
            line.append(stairs.isPresent() ? ", stairs down" : ", stairs standing").append(tunnel.isPresent() ? ", tunnel buried" : ", tunnel open")
                    .append(chamber.isPresent() ? ", chamber buried" : ", chamber open");
        }
        return line.toString();
    }

    /** A click on the lift's controls; whether it was one. */
    boolean click(Player player, Block block) {
        var post = controls.getBlock();
        if (!progress.underway() || !block.equals(post) && !block.equals(post.getRelative(0, 1, 0))) {
            return false;
        }
        switch (progress.step()) {
            case SEARCH -> game.feedback(player, "quest.lift-broken");
            case REPAIR -> game.feedback(player, "quest.lift-repair");
            case READY -> call(player);
            default -> { }
        }
        return true;
    }

    void sneaked(Player player) {
        if (progress.step() == QuestProgress.Step.READY && atControls(player)) {
            call(player);
        }
    }

    /** Whether the player is repairing the lift. */
    boolean holding(Player player) {
        return player.getUniqueId().equals(repairer);
    }

    /** Whether the quest's line holds the player's action bar: repairing, waiting on the platform or riding down. */
    boolean ownsActionBar(Player player) {
        return holding(player) || progress.step() == QuestProgress.Step.BOARDING && aboard(player.getLocation())
                || ride.filter(running -> running.riding(player)).isPresent();
    }

    /** From the lift's departure until Exemplar 7 falls, the run waits for the quest. */
    boolean holdsRun() {
        return progress.holdsRun();
    }

    /** Where a fighter who comes back during the fight stands: in front of the tunnel, inside the boss's arena. */
    Optional<Location> floor() {
        return arrivedAt >= 0 && progress.holdsRun() ? Optional.of(spots.lift().exit().clone()) : Optional.empty();
    }

    /** Whether the lift keeps {@code player} on {@code vehicle} on its way down. */
    boolean keepsRiding(Player player, Entity vehicle) {
        return ride.filter(running -> running.holds(player, vehicle)).isPresent();
    }

    Optional<GameSidebar.Section> section(Player viewer) {
        if (!progress.underway()) {
            return Optional.empty();
        }
        var messages = PaperLanguage.messages(game.messages(), viewer);
        var value = progress.step() == QuestProgress.Step.BOARDING && boarded.isPresent()
                ? messages.get(boarded.get().counting() ? "quest.step.departing" : "quest.step.boarding", counts(boarded.get()))
                : messages.get("quest.step." + progress.step().key(), Formatter.number("found", progress.found()),
                        Formatter.number("total", QuestPart.values().length));
        return Optional.of(new GameSidebar.Section(messages.get("scoreboard.quest", GameSidebar.icons(viewer)), value));
    }

    void clear() {
        shown.forEach(each -> each.display().remove());
        shown.clear();
        unmark();
        ride.ifPresent(LiftRide::clear);
        ride = Optional.empty();
        repairer = null;
    }

    private void search(int tick) {
        if (tick % CHECK_TICKS != 0) {
            return;
        }
        for (var each : List.copyOf(shown)) {
            var at = each.display().getLocation();
            game.fighters().stream().filter(player -> player.getWorld().equals(at.getWorld())
                    && player.getLocation().add(0, 1, 0).distanceSquared(at) <= config.pickupRadius() * config.pickupRadius())
                    .findFirst().ifPresent(player -> take(each, player));
        }
    }

    private void take(Shown each, Player player) {
        if (!progress.find(each.part())) {
            return;
        }
        var at = each.display().getLocation();
        each.display().remove();
        shown.remove(each);
        at.getWorld().spawnParticle(Particle.WAX_OFF, at, 12, 0.3, 0.3, 0.3, 0.5);
        at.getWorld().playSound(at, Sound.ENTITY_ITEM_PICKUP, SoundCategory.MASTER, 1, 0.7f);
        Sounds.PURCHASE.playToAll();
        PaperLanguage.broadcast(language -> {
            var localized = game.messages().forLanguage(language);
            return localized.get("quest.found", Placeholder.unparsed("player", player.getName()),
                    Placeholder.component("part", localized.get("quest.part." + each.part().key())),
                    Formatter.number("found", progress.found()), Formatter.number("total", QuestPart.values().length));
        });
        if (progress.step() == QuestProgress.Step.REPAIR) {
            game.broadcast("quest.parts-complete");
            radio("parts");
            mark();
        }
        game.refreshSidebar();
    }

    /** The lever and its post glow through walls, so the team finds where the parts go from anywhere near the lift. */
    private void mark() {
        var post = controls.getBlock();
        for (var block : List.of(post, post.getRelative(BlockFace.UP))) {
            marker.add(block.getWorld().spawn(block.getLocation(), BlockDisplay.class, display -> {
                display.setBlock(block.getBlockData());
                display.setTransformation(new Transformation(new Vector3f(-MARK_GROWTH / 2), new Quaternionf(), new Vector3f(1 + MARK_GROWTH),
                        new Quaternionf()));
                display.setBrightness(LIT);
                display.setGlowing(true);
                display.setGlowColorOverride(MARK);
                display.setPersistent(false);
            }));
        }
    }

    private void unmark() {
        marker.forEach(Entity::remove);
        marker.clear();
    }

    /** Like the generator after an outage: progress grows while one fighter sneaks at the controls and resets when nobody does. */
    private void repair(int tick) {
        if (tick % CHECK_TICKS != 0) {
            return;
        }
        if (tick % 20 == 0) {
            controls.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, controls.clone().add(0, 1.2, 0), 6, 0.3, 0.3, 0.3);
        }
        var holder = game.fighters().stream().filter(player -> player.isSneaking() && atControls(player)).findFirst();
        repairer = holder.map(Player::getUniqueId).orElse(null);
        if (holder.isEmpty()) {
            repairTicks = 0;
            return;
        }
        var player = holder.get();
        if (!game.powered()) {
            game.status(player, game.messages(player).get("quest.no-power"));
            return;
        }
        repairTicks += CHECK_TICKS;
        if (repairTicks < config.repairTicks()) {
            game.status(player, game.messages(player).get("quest.repairing", Formatter.number("progress", 100 * repairTicks / config.repairTicks())));
            if (tick % 10 == 0) {
                controls.getWorld().playSound(controls, Sound.BLOCK_ANVIL_USE, SoundCategory.MASTER, 0.4f, 1.4f);
            }
            return;
        }
        repaired(player);
    }

    private void repaired(Player player) {
        if (!progress.repair()) {
            return;
        }
        repairer = null;
        unmark();
        controls.getWorld().playSound(controls, Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.MASTER, 1.5f, 1.2f);
        Sounds.PURCHASE.play(player);
        game.broadcast("quest.repaired", Placeholder.unparsed("player", player.getName()));
        game.refreshSidebar();
    }

    /** A pull of the lever calls the lift, which then waits for everyone. */
    private void call(Player player) {
        if (!progress.board()) {
            return;
        }
        boarding = new Boarding(config.countdownTicks());
        controls.getWorld().playSound(controls, Sound.BLOCK_LEVER_CLICK, SoundCategory.BLOCKS, 1, 0.6f);
        var top = spots.lift().top();
        top.getWorld().playSound(top, Sound.BLOCK_PISTON_EXTEND, SoundCategory.BLOCKS, 1.5f, 0.5f);
        game.broadcast("quest.boarding", Placeholder.unparsed("player", player.getName()));
        board(game.tickNumber());
    }

    /**
     * Counts who of those on their feet stands on the platform; with all of them there, the countdown runs and its end
     * sends the lift down with everyone on it, the downed as well.
     */
    private void board(int tick) {
        var standing = game.fighters();
        var aboard = standing.stream().filter(player -> aboard(player.getLocation())).toList();
        var before = boarded;
        var now = boarding.check(ids(standing), ids(aboard), tick);
        boarded = Optional.of(now);
        if (now.leaves()) {
            depart(riders(), tick);
            return;
        }
        var top = spots.lift().top();
        boolean started = now.counting() && before.map(state -> !state.counting()).orElse(true);
        if (started) {
            Sounds.CORE_ALARM.playToAll();
            if (!radioed) {
                radioed = true;
                radio("descent");
            }
        }
        if (!now.counting() && before.filter(Boarding.State::counting).isPresent()) {
            top.getWorld().playSound(top, Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.BLOCKS, 1.5f, 0.5f);
            standing.forEach(player -> game.feedback(player, "quest.boarding-cancelled"));
        }
        if (now.counting() && (started || before.map(state -> seconds(state) != seconds(now)).orElse(true))) {
            top.getWorld().playSound(top, Sound.BLOCK_BELL_USE, SoundCategory.MASTER, 2, 0.6f);
            aboard.forEach(player -> Sounds.countdownTick(player, seconds(now)));
        }
        aboard.forEach(player -> game.status(player, game.messages(player).get(
                now.counting() ? "quest.departing" : "quest.aboard", counts(now))));
        if (before.map(state -> state.aboard() != now.aboard() || state.needed() != now.needed() || seconds(state) != seconds(now)).orElse(true)) {
            game.refreshSidebar();
        }
    }

    /** Everyone still in the run on the platform, standing or down. */
    private List<Player> riders() {
        return game.team().stream().filter(this::inGame).filter(player -> aboard(player.getLocation())).toList();
    }

    /** For /zdebug: whoever stands on the platform and every fighter near the caller, put onto it. */
    private List<Player> debugRiders(Player caller) {
        var riders = game.team().stream().filter(this::inGame)
                .filter(player -> aboard(player.getLocation()) || game.fighting(player) && near(player, caller)).toList();
        for (int index = 0; index < riders.size(); index++) {
            var rider = riders.get(index);
            if (!aboard(rider.getLocation())) {
                var spot = spots.lift().top().clone().add((index % 3 - 1) * DEBUG_SPREAD, 0, (index / 3 % 3 - 1) * DEBUG_SPREAD);
                spot.setYaw(rider.getLocation().getYaw());
                spot.setPitch(rider.getLocation().getPitch());
                rider.teleport(spot);
            }
        }
        return riders;
    }

    private void depart(List<Player> riders, int tick) {
        if (!progress.depart()) {
            return;
        }
        boarded = Optional.empty();
        if (!radioed) {
            radioed = true;
            radio("descent");
        }
        game.arena().roomAt(spots.lift().bottom()).ifPresent(room -> game.arena().unlock(room.id()));
        ride = Optional.of(new LiftRide(game, spots.lift(), riders, config.holdTicks(), config.glideTicks(), tick));
        game.pauseWave();
        game.broadcast("quest.generator");
        game.fighters().forEach(player -> player.playSound(player, Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.MASTER, 1, 0.5f));
        game.refreshSidebar();
    }

    /** Halfway through the glide the boss breaks out; at the bottom the riders step off. */
    private void ride(int tick) {
        if (ride.isEmpty()) {
            return;
        }
        var running = ride.get();
        if (progress.step() == QuestProgress.Step.DESCENT && running.progress(tick) >= HALFWAY) {
            breakOut(tick);
        }
        if (!running.tick(tick)) {
            ride = Optional.empty();
            arrivedAt = tick;
            game.refreshSidebar();
        }
    }

    /** On the lift's platform: within the shaft's footprint, standing at its top. */
    private boolean aboard(Location feet) {
        var top = spots.lift().top();
        var level = feet.clone();
        level.setY(spots.lift().shaft().minY());
        return feet.getWorld().equals(top.getWorld()) && spots.lift().shaft().contains(level) && Math.abs(feet.getY() - top.getY()) <= RIDE_HEIGHT;
    }

    private void awaken(int tick) {
        if ((tick - breakoutAt) % RUMBLE_TICKS == 0) {
            wall.getWorld().playSound(wall, Sound.ENTITY_WARDEN_HEARTBEAT, SoundCategory.HOSTILE, 4, 0.5f);
            wall.getWorld().spawnParticle(Particle.BLOCK, wall, 20, 0.6, 2, 2, Material.REINFORCED_DEEPSLATE.createBlockData());
        }
        if (tick >= breakoutAt) {
            breakOut(tick);
        }
    }

    /** One of Dr. Winter's recordings, heard by everyone in the arena, its words in chat for whoever lacks the pack or the sound. */
    private void radio(String key) {
        var messages = game.messages();
        PaperLanguage.broadcast(language -> {
            var localized = messages.forLanguage(language);
            return localized.get("quest.radio.said", Placeholder.unparsed("line", localized.raw("quest.radio." + key)));
        });
        game.arena().world().getPlayers().forEach(player -> player.playSound(player, RADIO + key, SoundCategory.VOICE, 1, 1));
    }

    /**
     * The wall bursts and Exemplar 7 comes out charging into the stairs, its brood following in front of the opening;
     * the wave waits meanwhile. Without a boss to call the quest ends here, and the gate opens for the way back up.
     */
    private void breakOut(int tick) {
        if (!progress.breakOut()) {
            return;
        }
        var called = game.enemies().summonBoss(EnemyKind.EXEMPLAR7, spots.bossSpawn());
        if (called.isEmpty()) {
            log.warn("Exemplar 7 could not be called; the Kammer 7 quest ends here");
            progress.abandon();
            openGate();
            game.refreshSidebar();
            return;
        }
        fight = called;
        brokeOutAt = tick;
        game.pauseWave();
        Rubble.shatter(wall.getWorld(), spots.wall(), wall, intoSilo());
        chamber = Optional.empty();
        game.announce("quest.breakout", Sounds.CORE_DESTROYED);
        radio("breakout");
        var boss = called.get();
        boss.listen(listener);
        boss.addsFrom(spots.front());
        if (stairs.isEmpty() && !boss.script(BREACH, spots.charge().toVector())) {
            log.warn("Exemplar 7 has no {} move; the gallery stairs come down at once", BREACH);
            bringDownStairs(spots.charge(), tick);
        }
        game.refreshSidebar();
    }

    private void openGate() {
        game.arena().doors().stream().filter(door -> door.id().equals(spots.gate()) && !game.arena().opened(door)).findFirst()
                .ifPresent(door -> {
                    game.openDoor(door);
                    game.broadcast("quest.gate-open");
                });
    }

    /** The stairs giving way and their dust, the tunnel caving in once the riders are out and the chamber once its boss is. */
    private void collapse(int tick) {
        var world = wall.getWorld();
        if (stairs.isEmpty() && brokeOutAt >= 0 && tick >= brokeOutAt + STAIRS_LATEST) {
            bringDownStairs(spots.charge(), tick);
        }
        stairs.ifPresent(falling -> {
            var due = falling.due(tick);
            if (!due.isEmpty()) {
                Rubble.crumble(world, due);
            }
            if (falling.done() && tick < falling.endsAt() + config.dustTicks() && tick % DUST_TICKS == 0) {
                Rubble.dust(world, falling.cells());
            }
        });
        if (tunnel.isEmpty() && arrivedAt >= 0 && tick % CHECK_TICKS == 0) {
            seal(tick);
        }
        tunnel.ifPresent(burying -> {
            var due = burying.due(tick);
            if (!due.isEmpty()) {
                game.team().stream().filter(this::inGame).filter(this::behind).forEach(this::toExit);
                Rubble.bury(world, due, config.rubble(), towardFloor());
            }
        });
        if (chamber.isEmpty() && stairs.isPresent() && tick % CHECK_TICKS == 0) {
            closeChamber(tick);
        }
        chamber.filter(ignored -> bossOut()).ifPresent(burying -> {
            var due = burying.due(tick);
            if (!due.isEmpty()) {
                evacuate();
                Rubble.bury(world, due, config.rubble(), intoSilo());
            }
        });
    }

    /** The gallery stairs come down in a ripple from {@code from}, where the charge struck them. */
    private void bringDownStairs(Location from, int tick) {
        if (stairs.isPresent() || !progress.holdsRun()) {
            return;
        }
        var world = from.getWorld();
        var stages = Collapse.stages(spots.galleryStairs(), cell -> !world.getBlockAt(cell.blockX(), cell.blockY(), cell.blockZ()).getType().isAir(),
                from.toVector(), Math.max(1, config.collapseTicks() / 2));
        stairs = Optional.of(new Collapse(stages, config.collapseTicks(), tick));
        Rubble.quake(world, from);
        game.broadcast("quest.stairs-down");
    }

    /**
     * The tunnel caves in once nobody on their feet is left in it, or at the latest a few seconds after the arrival.
     * Before each stage whoever is behind the rubble, standing or down, is put in front of it, so nobody who steps back
     * in is buried; as it starts, so is anyone on their feet outside the silo, who would have no way down.
     */
    private void seal(int tick) {
        if (!progress.holdsRun()) {
            return;
        }
        var behind = game.team().stream().filter(this::inGame).filter(this::behind).toList();
        if (behind.stream().anyMatch(game::fighting) && tick < arrivedAt + config.tunnelTicks()) {
            return;
        }
        var lift = spots.lift();
        var silo = game.arena().roomAt(lift.bottom());
        var astray = game.fighters().stream().filter(player -> !behind.contains(player)
                && !game.arena().roomAt(player.getLocation().add(0, 0.5, 0)).equals(silo)).toList();
        Stream.concat(behind.stream(), astray.stream()).forEach(this::toExit);
        var world = lift.bottom().getWorld();
        var stages = Collapse.stages(List.of(lift.rubble()), cell -> world.getBlockAt(cell.blockX(), cell.blockY(), cell.blockZ()).getType().isAir(),
                lift.bottom().toVector(), CAVE_IN_STAGES);
        tunnel = Optional.of(new Collapse(stages, CAVE_IN_TICKS, tick));
        game.broadcast("quest.tunnel-down");
    }

    /**
     * Once Exemplar 7 has charged out onto the floor, its chamber caves in and rubble fills the opening flush with the
     * silo wall, so nobody hides in the recess, held there by the move guard deeper in. Before each stage whoever is
     * inside, standing or down, is put in front of it, and while the boss is back in the opening the rubble waits.
     */
    private void closeChamber(int tick) {
        if (!progress.holdsRun() || !bossOut()) {
            return;
        }
        var world = wall.getWorld();
        var stages = Collapse.stages(List.of(spots.wall()), cell -> world.getBlockAt(cell.blockX(), cell.blockY(), cell.blockZ()).getType().isAir(),
                spots.bossSpawn().toVector(), CAVE_IN_STAGES);
        chamber = Optional.of(new Collapse(stages, CAVE_IN_TICKS, tick));
    }

    /** Its whole drawn body, not the small mob under it, is out of the chamber and clear of where evacuees are set down. */
    private boolean bossOut() {
        return fight.map(BossFight::mob).filter(Entity::isValid).map(game.enemies()::bounds)
                .filter(body -> !spots.inChamber(body) && !body.clone().expand(FRONT_CLEARANCE).contains(spots.front().toVector())).isPresent();
    }

    private void evacuate() {
        game.team().stream().filter(this::inGame).filter(player -> spots.inChamber(player.getBoundingBox())).forEach(player -> {
            var front = spots.front().clone();
            front.setPitch(player.getLocation().getPitch());
            game.place(player, front);
        });
    }

    private void toExit(Player player) {
        var exit = spots.lift().exit().clone();
        exit.setPitch(player.getLocation().getPitch());
        game.place(player, exit);
    }

    /** In the shaft or the tunnel, where the rubble will close off. */
    private boolean behind(Player player) {
        var lift = spots.lift();
        var body = player.getBoundingBox();
        return player.getWorld().equals(lift.bottom().getWorld()) && (body.overlaps(lift.shaft().bounds()) || body.overlaps(lift.tunnel().bounds()));
    }

    private Vector intoSilo() {
        return spots.arenaCenter().toVector().subtract(wall.toVector()).setY(0).normalize();
    }

    private Vector towardFloor() {
        var rubble = spots.lift().rubble().bounds().getCenter();
        return spots.lift().exit().toVector().subtract(rubble).setY(0).normalize();
    }

    /** At each of Exemplar 7's phase roars whoever is down or out comes back in front of the tunnel, as a wave's end would. */
    private void bringBack() {
        if (arrivedAt >= 0 && game.needsRevive()) {
            game.teamRevive();
            game.broadcast("quest.returned");
        }
    }

    /** A real death has already moved the quest on, so a boss still missing here left without one. */
    private void rearm(int tick) {
        if (fight.map(called -> !called.mob().isValid()).orElse(true) && progress.rearm()) {
            fight = Optional.empty();
            breakoutAt = tick + config.breakoutTicks();
            game.refreshSidebar();
        }
    }

    private void victory() {
        if (!progress.defeat()) {
            return;
        }
        for (var player : Bukkit.getOnlinePlayers()) {
            var localized = game.messages(player);
            var title = Title.title(localized.get("quest.won.title"), localized.get("quest.won.subtitle"), TITLE_TIMES);
            BlockcraftApi.get().notifications().important(player, title, Sounds.WIN);
        }
        if (!game.debug().used()) {
            game.team().forEach(this::reward);
        }
        game.winByQuest(config.victoryTicks());
        game.refreshSidebar();
    }

    /** The first kill is a secret, as a note's first read is: an unlock that pays coins. */
    private void reward(Player player) {
        var api = BlockcraftApi.get();
        var uuid = player.getUniqueId();
        var name = api.realName(player);
        api.playerTasks().write(player, () -> rewards.grant(uuid, name, SECRET, config.coins()), granted -> {
            if (granted) {
                var tags = TagResolver.resolver(Formatter.number("coins", config.coins()));
                api.notifications().reward(player, Title.title(game.messages(player).get("quest.secret-title", tags),
                        game.messages(player).get("quest.secret-subtitle", tags), TITLE_TIMES), Sounds.SECRET);
                player.sendMessage(game.messages(player).get("quest.secret", tags));
            }
        });
    }

    private boolean inGame(Player player) {
        return game.fighting(player) || game.downed(player);
    }

    private static TagResolver counts(Boarding.State state) {
        return TagResolver.resolver(Formatter.number("aboard", state.aboard()), Formatter.number("needed", state.needed()),
                Formatter.number("seconds", seconds(state)));
    }

    private static int seconds(Boarding.State state) {
        return (state.left().orElse(0) + 19) / 20;
    }

    private static Set<UUID> ids(List<Player> players) {
        return players.stream().map(Player::getUniqueId).collect(Collectors.toSet());
    }

    private static boolean near(Player fighter, Player caller) {
        return fighter.getWorld().equals(caller.getWorld()) && fighter.getLocation().distanceSquared(caller.getLocation()) <= DEBUG_RIDE_RADIUS * DEBUG_RIDE_RADIUS;
    }

    private boolean atControls(Player player) {
        return game.fighting(player) && player.getWorld().equals(controls.getWorld())
                && player.getLocation().distanceSquared(controls) <= config.controlsRadius() * config.controlsRadius();
    }

    private static double spin(int tick) {
        return Math.PI * 2 * tick / SPIN_TURN_TICKS;
    }

    private static Transformation pose(double angle) {
        return new Transformation(new Vector3f(), new Quaternionf().rotateY((float) angle), new Vector3f(PART_SCALE), new Quaternionf());
    }
}

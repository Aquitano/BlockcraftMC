package me.blockcraft.zombies.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.game.BlockChanges;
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
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Display;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The secret of Silo 7: the first power start plays Dr. Winter's recording, the team finds three parts for the freight
 * lift in the workshop and repairs it, and the ride down wakes Exemplar 7. It breaks through its wall with the next
 * wave, which then sends nobody more and has no time limit, and killing it wins the run.
 */
final class ChamberQuest {

    static final String SECRET = "zombies.secret.exemplar7";
    private static final String RADIO = "blockcraft:zombies.radio.winter.";
    private static final int CHECK_TICKS = 5;
    private static final int SPIN_TICKS = 10;
    private static final int SPIN_TURN_TICKS = 120;
    private static final int RUMBLE_TICKS = 40;
    private static final float PART_SCALE = 0.6f;
    private static final double RIDE_HEIGHT = 1.5;
    private static final double FRAGMENT_SHARE = 0.2;
    private static final double DEBUG_RIDE_RADIUS = 8;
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
    private final Location controls;
    private final Location wall;
    private UUID repairer;
    private int repairTicks;
    private int departAt;
    private int breakoutAt;
    private Optional<BossFight> fight = Optional.empty();

    ChamberQuest(ZombiesGame game, QuestSpots spots, ZombiesConfig.Quest config, Logger log) {
        this.game = game;
        this.spots = spots;
        this.config = config;
        this.log = log;
        this.controls = spots.controls().toBlockLocation().add(0.5, 0, 0.5);
        var box = spots.wall();
        this.wall = new Location(spots.controls().getWorld(), (box.minX() + box.maxX() + 1) / 2.0, (box.minY() + box.maxY() + 1) / 2.0,
                (box.minZ() + box.maxZ() + 1) / 2.0);
    }

    /** Telling items from blocks needs the server's registries, so the config's parts are checked here. */
    static void check(ZombiesConfig.Quest config) {
        config.items().forEach((part, item) -> {
            if (!item.isItem()) {
                throw new IllegalStateException("config.yml: quest.items." + part.key() + " must be an item, not " + item);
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
        switch (progress.step()) {
            case SEARCH -> search(tick);
            case REPAIR -> repair(tick);
            case DESCENT -> descend(tick);
            case AWAKENING -> awaken(tick);
            case FIGHT -> rearm(tick);
            case DORMANT, READY, DONE -> { }
        }
    }

    QuestProgress.Step step() {
        return progress.step();
    }

    /**
     * Plays every step before {@code target} as it would end, with {@code caller} as the one who did it; the ride takes
     * whoever stands on the platform or near the caller. A breakout needs a running wave. Returns the step it got to.
     */
    QuestProgress.Step skipTo(QuestProgress.Step target, Player caller) {
        while (progress.step().compareTo(target) < 0) {
            var before = progress.step();
            switch (before) {
                case DORMANT -> hook();
                case SEARCH -> List.copyOf(shown).forEach(each -> take(each, caller));
                case REPAIR -> repaired(caller);
                case READY -> depart();
                case DESCENT -> arrive(game.fighters().stream().filter(fighter -> riding(fighter.getLocation())
                        || near(fighter, caller)).toList(), game.tickNumber());
                case AWAKENING -> {
                    if (game.inWave() && progress.breakOut()) {
                        breakOut();
                    }
                }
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
        return switch (progress.step()) {
            case SEARCH -> "search, parts " + progress.found() + "/" + QuestPart.values().length;
            case DESCENT -> "descent, arrives in " + Math.max(0, departAt - now) / 20 + " s";
            case AWAKENING -> "awakening, breakout in " + Math.max(0, breakoutAt - now) / 20 + " s" + (game.inWave() ? "" : " once a wave runs");
            default -> progress.step().key();
        };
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
            case READY -> depart();
            default -> { }
        }
        return true;
    }

    void sneaked(Player player) {
        if (progress.step() == QuestProgress.Step.READY && atControls(player)) {
            depart();
        }
    }

    /** Whether the player is repairing the lift, which keeps the action bar for its progress. */
    boolean holding(Player player) {
        return player.getUniqueId().equals(repairer);
    }

    /** Only while someone fights it below: a team that stays up top still runs out of time. */
    boolean holdsClock() {
        if (progress.step() != QuestProgress.Step.FIGHT) {
            return false;
        }
        var silo = game.arena().roomAt(spots.liftBottom());
        return silo.isPresent() && game.fighters().stream()
                .anyMatch(fighter -> game.arena().roomAt(fighter.getLocation().add(0, 0.5, 0)).equals(silo));
    }

    Optional<GameSidebar.Section> section(Player viewer) {
        if (!progress.underway()) {
            return Optional.empty();
        }
        var messages = game.messages();
        var value = messages.get("quest.step." + progress.step().key(), Formatter.number("found", progress.found()),
                Formatter.number("total", QuestPart.values().length),
                Formatter.number("seconds", Math.max(0, departAt - game.tickNumber() + 19) / 20));
        return Optional.of(new GameSidebar.Section(messages.get("scoreboard.quest", GameSidebar.icons(viewer)), value));
    }

    void clear() {
        shown.forEach(each -> each.display().remove());
        shown.clear();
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
        game.broadcast("quest.found", Placeholder.unparsed("player", player.getName()),
                Placeholder.component("part", game.messages().get("quest.part." + each.part().key())),
                Formatter.number("found", progress.found()), Formatter.number("total", QuestPart.values().length));
        if (progress.step() == QuestProgress.Step.REPAIR) {
            game.broadcast("quest.parts-complete");
            radio("parts");
        }
        game.refreshSidebar();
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
            game.status(player, game.messages().get("quest.no-power"));
            return;
        }
        repairTicks += CHECK_TICKS;
        if (repairTicks < config.repairTicks()) {
            game.status(player, game.messages().get("quest.repairing", Formatter.number("progress", 100 * repairTicks / config.repairTicks())));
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
        controls.getWorld().playSound(controls, Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.MASTER, 1.5f, 1.2f);
        Sounds.PURCHASE.play(player);
        game.broadcast("quest.repaired", Placeholder.unparsed("player", player.getName()));
        game.refreshSidebar();
    }

    private void depart() {
        if (!progress.depart()) {
            return;
        }
        departAt = game.tickNumber() + config.countdownTicks();
        game.broadcast("quest.countdown", Formatter.number("seconds", config.countdownTicks() / 20));
        Sounds.CORE_ALARM.playToAll();
        radio("descent");
        game.refreshSidebar();
    }

    private void descend(int tick) {
        if ((departAt - tick) % 20 == 0) {
            spots.liftTop().getWorld().playSound(spots.liftTop(), Sound.BLOCK_BELL_USE, SoundCategory.MASTER, 2, 0.6f);
            game.refreshSidebar();
        }
        if (tick >= departAt) {
            arrive(game.fighters().stream().filter(fighter -> riding(fighter.getLocation())).toList(), tick);
        }
    }

    /** The lift reaches the bottom with {@code riders}; one who was not on its platform lands at the shaft's foot. */
    private void arrive(List<Player> riders, int tick) {
        if (!progress.arrive()) {
            return;
        }
        game.arena().doors().stream().filter(door -> door.id().equals(spots.gate()) && !game.arena().opened(door)).findFirst()
                .ifPresent(door -> {
                    game.openDoor(door);
                    game.broadcast("quest.gate-open");
                });
        var top = spots.liftTop();
        top.getWorld().playSound(top, Sound.BLOCK_PISTON_CONTRACT, SoundCategory.MASTER, 2, 0.5f);
        top.getWorld().playSound(top, Sound.BLOCK_CHAIN_FALL, SoundCategory.MASTER, 2, 0.6f);
        for (var rider : riders) {
            var feet = rider.getLocation();
            var below = spots.liftBottom().clone().add(riding(feet) ? feet.toVector().subtract(top.toVector()) : new Vector());
            if (!below.getBlock().isPassable() || !below.clone().add(0, 1, 0).getBlock().isPassable()) {
                below = spots.liftBottom().clone();
            }
            below.setYaw(feet.getYaw());
            below.setPitch(feet.getPitch());
            rider.teleport(below, PlayerTeleportEvent.TeleportCause.PLUGIN);
        }
        spots.liftBottom().getWorld().playSound(spots.liftBottom(), Sound.BLOCK_ANVIL_LAND, SoundCategory.MASTER, 1.5f, 0.5f);
        game.broadcast("quest.generator");
        game.fighters().forEach(player -> player.playSound(player, Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.MASTER, 1, 0.5f));
        breakoutAt = tick + config.breakoutTicks();
        game.refreshSidebar();
    }

    /** On the lift's platform: within the shaft's footprint, standing at its top. */
    private boolean riding(Location feet) {
        var top = spots.liftTop();
        var level = feet.clone();
        level.setY(spots.shaft().minY());
        return feet.getWorld().equals(top.getWorld()) && spots.shaft().contains(level) && Math.abs(feet.getY() - top.getY()) <= RIDE_HEIGHT;
    }

    private void awaken(int tick) {
        if ((tick - breakoutAt) % RUMBLE_TICKS == 0) {
            wall.getWorld().playSound(wall, Sound.ENTITY_WARDEN_HEARTBEAT, SoundCategory.HOSTILE, 4, 0.5f);
            wall.getWorld().spawnParticle(Particle.BLOCK, wall, 20, 0.6, 2, 2, Material.REINFORCED_DEEPSLATE.createBlockData());
        }
        if (tick >= breakoutAt && game.inWave() && progress.breakOut()) {
            breakOut();
        }
    }

    /** One of Dr. Winter's recordings, heard by everyone in the arena, its words in chat for whoever lacks the pack or the sound. */
    private void radio(String key) {
        var messages = game.messages();
        Bukkit.broadcast(messages.get("quest.radio.said", Placeholder.unparsed("line", messages.raw("quest.radio." + key))));
        game.arena().world().getPlayers().forEach(player -> player.playSound(player, RADIO + key, SoundCategory.VOICE, 1, 1));
    }

    private void breakOut() {
        game.enemies().stopSpawning();
        game.cancelPendingEvent();
        shatter();
        game.announce("quest.breakout", Sounds.CORE_DESTROYED);
        radio("breakout");
        fight = game.enemies().summonBoss(EnemyKind.EXEMPLAR7, spots.bossSpawn());
        fight.ifPresentOrElse(called -> called.listen(new BossFight.Listener() {
            @Override
            public void defeated() {
                victory();
            }
        }), () -> {
            log.warn("Exemplar 7 could not be called; the Kammer 7 quest ends here");
            progress.abandon();
        });
        game.refreshSidebar();
    }

    /** The wall goes the replay-safe way, and a few of its blocks fly into the silo. */
    private void shatter() {
        var world = wall.getWorld();
        var blocks = new LinkedHashMap<Block, BlockData>();
        spots.wall().blocks(world).stream().filter(block -> !block.getType().isAir()).forEach(block -> blocks.put(block, block.getBlockData()));
        BlockChanges.set(blocks.keySet(), Material.AIR);
        var toward = spots.arenaCenter().toVector().subtract(wall.toVector()).setY(0).normalize();
        var random = ThreadLocalRandom.current();
        blocks.forEach((block, data) -> {
            var at = block.getLocation().add(0.5, 0.5, 0.5);
            world.spawnParticle(Particle.BLOCK, at, 6, 0.4, 0.4, 0.4, data);
            if (random.nextDouble() < FRAGMENT_SHARE) {
                world.spawn(at, FallingBlock.class, fragment -> {
                    fragment.setBlockData(data);
                    fragment.setCancelDrop(true);
                    fragment.setDropItem(false);
                    fragment.setHurtEntities(false);
                    fragment.setPersistent(false);
                    fragment.setVelocity(toward.clone().multiply(random.nextDouble(0.4, 0.9))
                            .add(new Vector(random.nextDouble(-0.2, 0.2), random.nextDouble(0.2, 0.5), random.nextDouble(-0.2, 0.2))));
                });
            }
        });
        world.spawnParticle(Particle.EXPLOSION_EMITTER, wall, 2, 0.5, 2, 2);
        world.playSound(wall, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.HOSTILE, 4, 0.5f);
        world.playSound(wall, Sound.ENTITY_WITHER_BREAK_BLOCK, SoundCategory.HOSTILE, 4, 0.6f);
        world.playSound(wall, Sound.ENTITY_RAVAGER_ROAR, SoundCategory.HOSTILE, 4, 0.5f);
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
        var title = Title.title(game.messages().get("quest.won.title"), game.messages().get("quest.won.subtitle"), TITLE_TIMES);
        Bukkit.getOnlinePlayers().forEach(player -> BlockcraftApi.get().notifications().important(player, title, Sounds.WIN));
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
                api.notifications().reward(player, Title.title(game.messages().get("quest.secret-title", tags),
                        game.messages().get("quest.secret-subtitle", tags), TITLE_TIMES), Sounds.SECRET);
                player.sendMessage(game.messages().get("quest.secret", tags));
            }
        });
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

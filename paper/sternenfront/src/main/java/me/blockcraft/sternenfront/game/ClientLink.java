package me.blockcraft.sternenfront.game;

import me.blockcraft.api.config.BundledDefaults;
import me.blockcraft.api.pack.PackModel;
import me.blockcraft.client.protocol.Channels;
import me.blockcraft.client.protocol.Codec;
import me.blockcraft.client.protocol.ToClient;
import me.blockcraft.client.protocol.ToServer;
import me.blockcraft.sternenfront.combat.BattleEffects;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The game's side of the client mod's channels: it reads what the mod sends and tells it the arsenal, each new life,
 * how its gun stands after the shots it reported, every other bolt in range and where each bolt it draws stopped. A
 * heavy's siege mode changes how its gun fires, so a player's arsenal is sent again with each life and when a siege
 * starts and ends.
 */
public final class ClientLink {

    /** How the server checks the mod's shots, from {@code combat.client-shots}. */
    public static ClientShots.Rules shotRules(ConfigurationSection config) {
        var read = BundledDefaults.strict(config);
        return new ClientShots.Rules(Math.clamp(read.integer("combat.client-shots.grace-ticks"), 0, 10),
                Math.clamp(read.decimal("combat.client-shots.off-view-degrees"), 1, 180),
                Math.clamp(read.integer("combat.client-shots.vent-rewind-ticks"), 0, 20));
    }

    /** A tick's arcs show this long, so a message that comes late leaves no gap. */
    private static final int LIGHTNING_TICKS = 3;
    /**
     * Farther off a bolt's mark or flash is a speck that would only push a near one out of the mod's few slots, and the
     * entities an arc of Force lightning hangs on are out of the viewer's tracking range.
     */
    private static final double EFFECT_RANGE = 128;

    private final SternenfrontGame game;
    private final ClientShots.Rules shotRules;
    private final Set<UUID> sieging = new HashSet<>();
    private final ArsenalSends arsenalSends = new ArsenalSends();

    ClientLink(SternenfrontGame game, ClientShots.Rules shotRules) {
        this.game = game;
        this.shotRules = shotRules;
    }

    public ClientShots.Rules shotRules() {
        return shotRules;
    }

    /** Bytes on {@link Channels#INPUT}; anything they do not decode to is dropped. */
    public void receive(Player player, byte[] bytes) {
        Codec.decodeToServer(bytes).ifPresent(message -> {
            switch (message) {
                case ToServer.Hello() -> {
                    if (arsenalSends.answers(player.getUniqueId(), System.nanoTime())) {
                        game.clientHello(player);
                    }
                }
                case ToServer.Aim(boolean raised) -> game.clientAim(player, raised);
                case ToServer.Trigger(boolean down) -> game.clientTrigger(player, down);
                case ToServer.Shot shot -> game.clientShot(player, shot);
            }
        });
    }

    public void arsenal(Player player) {
        var weapons = Arrays.stream(Blaster.values()).filter(blaster -> blaster != Blaster.SPEEDER_CANNON)
                .collect(Collectors.toMap(Blaster::id, blaster -> weapon(player, blaster)));
        var bolt = game.effects().config().bolt();
        var look = new ToClient.Look(bolt.width(), bolt.length(), Bolts.MODEL_LENGTH, bolt.ownTrailSize(), bolt.trailSize(),
                (float) bolt.trailStep(), bolt.farEvery(), game.effects().config().muzzleFlash().ticks(), BattleEffects.TRACER_TICKS);
        send(player, new ToClient.Arsenal(weapons, game.config().heat(), look));
    }

    private ToClient.Weapon weapon(Player player, Blaster blaster) {
        var stats = game.firing(player, blaster);
        var aim = game.feel().aim();
        var flash = game.effects().config().muzzleFlash();
        boolean heavy = blaster.isLongRifle() || blaster.repeater();
        var sounds = blaster.repeater()
                ? List.of(new ToClient.Cue(blaster.shotSound().key(), 1),
                        new ToClient.Cue(SoundCue.BLASTER_HEAVY_THUMP.key(), game.effects().config().heavyBlaster().thumpVolume()))
                : List.of(new ToClient.Cue(blaster.shotSound().key(), 1));
        return new ToClient.Weapon(stats.mode(), stats.cooldownTicks(), stats.heat(), stats.bolts(), stats.burstTicks(),
                stats.spread(), stats.speed(), stats.range(), blaster.isLongRifle() && game.combat().config().precisionHitscan(),
                game.handling().factors(blaster), (float) stats.recoil(),
                new ToClient.Sight((float) (blaster.isLongRifle() ? aim.scopeZoom() : aim.zoom()), blaster.isLongRifle()),
                new ToClient.Report(sounds, heavy ? flash.ownScale() * flash.heavyScale() / flash.scale() : flash.ownScale(),
                        blaster.dual()));
    }

    /** A fresh deployment as {@code faction}, with the fighter's new seed and the arsenal as it fires now. */
    public void life(Player player, Fighter fighter, Faction faction) {
        logTally(player, fighter);
        arsenal(player);
        send(player, new ToClient.Life(fighter.spreadSeed(), fighter.shots().expected(), boltModel(faction), flashModel(faction),
                faction.bolt().asRGB()));
    }

    /** Where the bolt of {@code shooter}'s shot numbered {@code sequence} stopped, so their mod's drawing stops there too. */
    public void stopped(Player shooter, int sequence, double distance) {
        send(shooter, new ToClient.Stopped(sequence, (float) distance));
    }

    /**
     * Bolt {@code id} of {@code faction}, launched by {@code shooter} from {@code from} along {@code direction}: every mod
     * whose player is within {@link #EFFECT_RANGE} of its first {@code length} blocks draws it, except the shooter's when
     * it {@code drew} the bolt already. Returns the players told, who are to hear where it stopped.
     */
    List<Player> bolt(int id, LivingEntity shooter, boolean drew, Location from, Vector direction, BattleEffects.Muzzle muzzle,
                      double speed, double length, boolean hitscan, Faction faction) {
        var start = from.toVector();
        var line = direction.clone().normalize();
        var barrel = muzzle.at().toVector().subtract(start);
        var bytes = Codec.encode(new ToClient.Bolt(id, shooter.getEntityId(), from.getX(), from.getY(), from.getZ(),
                (float) line.getX(), (float) line.getY(), (float) line.getZ(),
                (float) barrel.getX(), (float) barrel.getY(), (float) barrel.getZ(), (float) speed, (float) length, hitscan,
                boltModel(faction), faction.bolt().asRGB(), flashModel(faction), muzzle.flash()));
        var viewers = from.getWorld().getPlayers().stream()
                .filter(viewer -> !(drew && viewer.equals(shooter)) && near(viewer.getEyeLocation().toVector(), start, line, length))
                .toList();
        viewers.forEach(viewer -> viewer.sendPluginMessage(game.plugin(), Channels.STATE, bytes));
        return viewers;
    }

    /** Whether {@code eye} is within {@link #EFFECT_RANGE} of the line {@code length} blocks long from {@code start} along {@code line}. */
    static boolean near(Vector eye, Vector start, Vector line, double length) {
        var toEye = eye.clone().subtract(start);
        double along = Math.clamp(toEye.dot(line), 0, length);
        return toEye.subtract(line.clone().multiply(along)).lengthSquared() <= EFFECT_RANGE * EFFECT_RANGE;
    }

    /** Where bolt {@code id} stopped, for each of {@code viewers}, whose mods were told of it. */
    void stopped(List<Player> viewers, int id, double distance) {
        var bytes = Codec.encode(new ToClient.Stopped(id, (float) distance));
        viewers.forEach(viewer -> viewer.sendPluginMessage(game.plugin(), Channels.STATE, bytes));
    }

    private static String boltModel(Faction faction) {
        return (faction == Faction.KOLONIEN ? PackModel.STERNENFRONT_BOLT_KOLONIEN : PackModel.STERNENFRONT_BOLT_HEGEMONIE).key();
    }

    private static String flashModel(Faction faction) {
        return "blockcraft:sternenfront/fx/flash_" + faction.key();
    }

    /** A bolt met {@code blocker}'s lit blade at {@code at}: every mod in range flashes it in the blade's colour. */
    public void deflected(Player blocker, Location at, boolean parried) {
        var blade = game.heroOf(blocker).map(hero -> game.heroes().sabers().colour(blocker, hero)).orElse(Color.WHITE);
        sendNear(at, new ToClient.Deflected(at.getX(), at.getY(), at.getZ(), blade.asRGB(), parried));
    }

    /** {@code faction}'s bolt or beam ended on {@code face} of a block at {@code at}: every mod in range marks it there. */
    public void impact(Location at, BlockFace face, Faction faction) {
        sendNear(at, new ToClient.Impact(at.getX(), at.getY(), at.getZ(), ToClient.Face.valueOf(face.name()), faction.bolt().asRGB()));
    }

    /**
     * This tick of {@code caster}'s Force lightning: arcs from {@code hand} to the chest of each of {@code struck}, or to
     * {@code air} when it struck nobody. Each mod in range is told the entities it draws, a body rig's torso where it
     * sees one.
     */
    public void lightning(Player caster, Location hand, List<LivingEntity> struck, Location air, double reach, long seed) {
        for (var viewer : caster.getLocation().getNearbyPlayers(EFFECT_RANGE)) {
            var to = struck.isEmpty() ? List.<ToClient.Anchor>of(new ToClient.Anchor.At(air.getX(), air.getY(), air.getZ()))
                    : struck.stream().map(target -> anchor(viewer, target, BattleEffects.chest(target))).toList();
            send(viewer, new ToClient.ForceLightning(caster.getEntityId(), anchor(viewer, caster, hand), to, (float) reach, seed,
                    LIGHTNING_TICKS));
        }
    }

    private ToClient.Anchor anchor(Player viewer, Entity actor, Location at) {
        var drawn = game.drawnAs(viewer, actor);
        var stands = drawn.getLocation();
        return new ToClient.Anchor.OnEntity(drawn.getEntityId(), (float) (at.getX() - stands.getX()),
                (float) (at.getY() - stands.getY()), (float) (at.getZ() - stands.getZ()));
    }

    /** An orbital strike's beacon marks {@code at}: every mod in the world stands a beam {@code height} blocks up from it. */
    public void beacon(Location at, float height, Color colour, int ticks) {
        sendAll(at, new ToClient.Beacon(at.getX(), at.getY(), at.getZ(), height, colour.asRGB(), ticks));
    }

    private void sendAll(Location at, ToClient message) {
        var bytes = Codec.encode(message);
        at.getWorld().getPlayers().forEach(viewer -> viewer.sendPluginMessage(game.plugin(), Channels.STATE, bytes));
    }

    private void sendNear(Location at, ToClient message) {
        var bytes = Codec.encode(message);
        at.getNearbyPlayers(EFFECT_RANGE).forEach(viewer -> viewer.sendPluginMessage(game.plugin(), Channels.STATE, bytes));
    }

    /** Once a tick: the arsenal again when a siege began or ended, and the gun's state when the client has news. */
    void tick(Player player, Fighter fighter, long tick) {
        boolean sieged = game.gadgets().sieging(player);
        if (sieged ? sieging.add(player.getUniqueId()) : sieging.remove(player.getUniqueId())) {
            arsenal(player);
        }
        fighter.shots().report(fighter.heat(), tick).ifPresent(state -> send(player, state));
    }

    void forget(Player player, Fighter fighter) {
        sieging.remove(player.getUniqueId());
        logTally(player, fighter);
    }

    /** The player's next connection brings a fresh mod, whose first {@code Hello} is answered. */
    void quit(Player player) {
        arsenalSends.forget(player.getUniqueId());
    }

    /** While the mod is tested, the log says how many of a life's shots the server refused, and why. */
    private void logTally(Player player, Fighter fighter) {
        var tally = fighter.shots().tally();
        if (!tally.empty()) {
            game.plugin().getSLF4JLogger().info("{} fired {} client shots last life, refused {}", player.getName(), tally.fired(),
                    tally.refused());
        }
    }

    private void send(Player player, ToClient message) {
        player.sendPluginMessage(game.plugin(), Channels.STATE, Codec.encode(message));
    }
}

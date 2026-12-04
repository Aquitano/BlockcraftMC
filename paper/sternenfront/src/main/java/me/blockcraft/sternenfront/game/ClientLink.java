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
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The game's side of the client mod's channels: it reads what the mod sends and tells it the arsenal, each new life,
 * how its gun stands after the shots it reported and where their bolts stopped. A heavy's siege mode changes how its gun fires, so a player's arsenal
 * is sent again with each life and when a siege starts and ends.
 */
public final class ClientLink {

    /** How the server checks the mod's shots, from {@code combat.client-shots}. */
    public static ClientShots.Rules shotRules(ConfigurationSection config) {
        var read = BundledDefaults.strict(config);
        return new ClientShots.Rules(Math.clamp(read.integer("combat.client-shots.grace-ticks"), 0, 10),
                Math.clamp(read.decimal("combat.client-shots.off-view-degrees"), 1, 180),
                Math.clamp(read.integer("combat.client-shots.vent-rewind-ticks"), 0, 20));
    }

    private final SternenfrontGame game;
    private final ClientShots.Rules shotRules;
    private final Set<UUID> sieging = new HashSet<>();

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
                case ToServer.Hello() -> game.clientHello(player);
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
        var look = new ToClient.Look(bolt.width(), bolt.length(), Bolts.MODEL_LENGTH, bolt.ownTrailSize(), (float) bolt.trailStep(),
                game.effects().config().muzzleFlash().ticks(), BattleEffects.TRACER_TICKS);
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
        var bolt = faction == Faction.KOLONIEN ? PackModel.STERNENFRONT_BOLT_KOLONIEN : PackModel.STERNENFRONT_BOLT_HEGEMONIE;
        send(player, new ToClient.Life(fighter.spreadSeed(), fighter.shots().expected(), bolt.key(),
                "blockcraft:sternenfront/fx/flash_" + faction.key(), faction.bolt().asRGB()));
    }

    /** Where the bolt of {@code shooter}'s shot numbered {@code sequence} stopped, so their mod's drawing stops there too. */
    public void stopped(Player shooter, int sequence, double distance) {
        send(shooter, new ToClient.Stopped(sequence, (float) distance));
    }

    /** A bolt met {@code blocker}'s lit blade at {@code at}: every mod in the world flashes it in the blade's colour. */
    public void deflected(Player blocker, Location at, boolean parried) {
        var blade = game.heroOf(blocker).map(hero -> game.heroes().sabers().colour(blocker, hero)).orElse(Color.WHITE);
        sendAll(at, new ToClient.Deflected(at.getX(), at.getY(), at.getZ(), blade.asRGB(), parried));
    }

    /** {@code faction}'s bolt or beam ended on {@code face} of a block at {@code at}: every mod in the world marks it there. */
    public void impact(Location at, BlockFace face, Faction faction) {
        sendAll(at, new ToClient.Impact(at.getX(), at.getY(), at.getZ(), ToClient.Face.valueOf(face.name()), faction.bolt().asRGB()));
    }

    private void sendAll(Location at, ToClient message) {
        var bytes = Codec.encode(message);
        at.getWorld().getPlayers().forEach(viewer -> viewer.sendPluginMessage(game.plugin(), Channels.STATE, bytes));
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

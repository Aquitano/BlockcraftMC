package me.blockcraft.sternenfront.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.presentation.PresentationScope;
import me.blockcraft.api.presentation.ScreenEffects;
import me.blockcraft.api.scene.Scenes;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

final class BattlePresentation implements AutoCloseable {

    /** What a title's fading in and out added to the time an announcement stood, which a line without fades keeps. */
    private static final int FADE_TICKS = 10;

    private final SternenfrontGame game;
    private final Map<UUID, PresentationScope> deployments = new HashMap<>();
    /** The screen's fades while a dead player is not deploying: into and out of the kill cam and the deploy screen. */
    private final Map<UUID, PresentationScope> cuts = new HashMap<>();
    /** How dark each player's last fade frame was, for the fade that takes over from it. */
    private final Map<UUID, Double> darkness = new HashMap<>();
    private final Map<Integer, PresentationScope> captures = new HashMap<>();
    private final DropshipLanding landing;

    BattlePresentation(SternenfrontGame game) {
        this.game = game;
        landing = new DropshipLanding(game, DropshipLanding.Settings.from(game.plugin().getConfig()));
    }

    void deploy(Player player, Runnable deploy) {
        if (deploying(player)) return;
        transition(player, deployments, deploy, false);
    }

    /** From one view of a dead player's to the next, as from the kill cam to the deploy screen: through black. */
    void cut(Player player, Runnable change) {
        transition(player, cuts, change, false);
    }

    /** Makes the change on a black screen, which then fades in. */
    void fadeIn(Player player, Runnable change) {
        transition(player, cuts, change, true);
    }

    /** Holds the screen black until the next cut or fade-in, or until the player deploys or leaves. */
    void black(Player player) {
        if (!fades(player)) return;
        var previous = release(player);
        var scope = own(player, cuts);
        ScreenEffects.frame(scope, player, 1, false);
        darkness.put(player.getUniqueId(), 1.0);
        previous.forEach(PresentationScope::close);
    }

    /** Ends a held black or a fade between dead views, which leaves a deployment's fade running. */
    void clearCut(Player player) {
        var scope = cuts.remove(player.getUniqueId());
        if (scope != null) scope.close();
    }

    private boolean fades(Player player) {
        return game.presentationConfig().deployment().fadeTicks() > 0 && game.presentationConfig().effects()
                && BlockcraftApi.get().resourcePack().applied(player) && !Scenes.isViewing(player);
    }

    /**
     * The player's current fades, which the caller closes once its own has drawn its first frame: closed before, they
     * would clear the screen for a frame in between.
     */
    private List<PresentationScope> release(Player player) {
        var previous = new ArrayList<PresentationScope>();
        for (var owners : List.of(deployments, cuts)) {
            var owned = owners.remove(player.getUniqueId());
            if (owned != null) previous.add(owned);
        }
        return previous;
    }

    private PresentationScope own(Player player, Map<UUID, PresentationScope> into) {
        var scope = new PresentationScope(game.plugin());
        into.put(player.getUniqueId(), scope);
        scope.own(() -> into.remove(player.getUniqueId(), scope));
        return scope;
    }

    private void transition(Player player, Map<UUID, PresentationScope> into, Runnable change, boolean fromBlack) {
        if (!fades(player)) {
            cancelFades(player);
            change.run();
            return;
        }
        int fadeTicks = game.presentationConfig().deployment().fadeTicks();
        var previous = release(player);
        var scope = own(player, into);
        var world = player.getWorld();
        DoubleConsumer frame = fade -> {
            darkness.put(player.getUniqueId(), fade);
            ScreenEffects.frame(scope, player, fade, false);
        };
        double left = previous.isEmpty() ? 0 : darkness.getOrDefault(player.getUniqueId(), 0.0);
        var transition = fromBlack ? DeploymentTransition.fromBlack(fadeTicks, change, frame)
                : DeploymentTransition.from(left, fadeTicks, change, frame);
        scope.own(transition::close);
        try {
            boolean done = transition.tick();
            previous.forEach(PresentationScope::close);
            if (done || scope.closed()) {
                scope.close();
                return;
            }
        } catch (RuntimeException failure) {
            previous.forEach(PresentationScope::close);
            scope.close();
            game.plugin().getSLF4JLogger().warn("Could not start screen transition", failure);
            return;
        }
        var task = new BukkitRunnable() {
            @Override
            public void run() {
                if (scope.closed()) return;
                if (!player.isOnline() || player.isDead() || player.getWorld() != world
                        || game.phase() != GamePhase.INGAME || !game.isPlaying(player) || Scenes.isViewing(player)) {
                    scope.close();
                    return;
                }
                try {
                    if (transition.tick()) scope.close();
                } catch (RuntimeException failure) {
                    scope.close();
                    game.plugin().getSLF4JLogger().warn("Screen transition failed", failure);
                }
            }
        }.runTaskTimer(game.plugin(), 1, 1);
        scope.own(task::cancel);
    }

    private void cancelFades(Player player) {
        release(player).forEach(PresentationScope::close);
    }

    /** See {@link DropshipLanding#board}. */
    boolean land(Player player, Faction faction, Spawn spawn, Location spot, boolean first, Consumer<Location> setDown) {
        return landing.board(player, faction, spawn, spot, first, setDown);
    }

    /** See {@link DropshipLanding#arrive}. */
    void arrive(Faction faction, Location spot) {
        landing.arrive(faction, spot);
    }

    void deployed(Player player, Spawn spawn) {
        if (!game.presentationConfig().deployment().briefing()) return;
        var messages = game.messages(player);
        var location = switch (spawn) {
            case Spawn.Headquarters ignored -> messages.get("deploy.headquarters");
            case Spawn.Post post -> messages.get("deploy.post", game.posts().name(post.index(), messages));
            case Spawn.Dropship ignored -> messages.get("deploy.dropship-plain");
        };
        int ticks = game.presentationConfig().deployment().bannerTicks();
        var place = Placeholder.component("location", location);
        var target = game.deployment().postToHeadFor(player);
        var line = target.isEmpty() ? messages.get("deploy.location", place)
                : messages.get(game.posts().owner(target.getAsInt()).equals(game.factionOf(player))
                ? "deploy.objective.hold" : "deploy.objective.take", place, game.posts().name(target.getAsInt(), messages));
        game.announce(player, line, ticks + FADE_TICKS);
    }

    void captured(int index, Faction faction, List<Player> present) {
        if (!game.presentationConfig().effects()) return;
        var capture = game.presentationConfig().capture();
        int duration = capture.ticks();
        if (duration == 0) return;
        var previous = captures.remove(index);
        if (previous != null) previous.close();
        var scope = new PresentationScope(game.plugin());
        captures.put(index, scope);
        scope.own(() -> captures.remove(index, scope));
        var center = game.map().posts().get(index).center().clone().add(0, 0.2, 0);
        double radius = capture.radius();
        int points = capture.points();
        var dust = new Particle.DustOptions(faction.bolt(), 1.2f);
        var task = new BukkitRunnable() {
            private int tick;

            @Override
            public void run() {
                if (scope.closed()) return;
                if (game.phase() != GamePhase.INGAME || tick >= duration) {
                    scope.close();
                    return;
                }
                double size = radius * (tick + 1.0) / duration;
                for (int point = 0; point < points; point++) {
                    double angle = point * Math.TAU / points;
                    center.getWorld().spawnParticle(Particle.DUST, center.getX() + Math.cos(angle) * size,
                            center.getY(), center.getZ() + Math.sin(angle) * size, 1, 0, 0, 0, 0, dust);
                }
                tick += 2;
            }
        }.runTaskTimer(game.plugin(), 0, 2);
        scope.own(task::cancel);
        present.stream().filter(player -> !Scenes.isViewing(player)).forEach(player -> {
            var messages = game.messages(player);
            game.announce(player, messages.get("post.capture-banner", game.posts().name(index, messages)), duration + FADE_TICKS);
        });
    }

    /** From the fade to their deployment until the player stands on their spawn, through any landing. */
    boolean deploying(Player player) {
        return deployments.containsKey(player.getUniqueId()) || landing.riding(player);
    }

    void cancel(Player player) {
        cancelFades(player);
        darkness.remove(player.getUniqueId());
        landing.cancel(player);
    }

    @Override
    public void close() {
        for (var scope : deployments.values().toArray(PresentationScope[]::new)) scope.close();
        for (var scope : cuts.values().toArray(PresentationScope[]::new)) scope.close();
        for (var scope : captures.values().toArray(PresentationScope[]::new)) scope.close();
        landing.close();
    }
}

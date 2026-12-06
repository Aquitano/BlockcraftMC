package me.blockcraft.sternenfront.game;

import com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.api.scenery.FurnitureSolids;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.sternenfront.config.FeelConfig;
import me.blockcraft.sternenfront.menu.DeployMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * A killed player's look at their killer: a display only they have follows behind and above the killer, looking at
 * them, and the player watches through it while their deploy menu is closed. A spectator's clicks never reach a menu, so
 * with the menu open they wait in adventure mode where the camera was, and sneaking, which would leave the camera, opens
 * the menu instead. A client spectates only an entity it has been sent, so the camera is spawned where the player
 * already is and the screen stays black until the player tracks it and the killer. When the shot ends the camera
 * drifts to the overview, where the deploy screen goes on without a cut.
 */
final class KillCam implements Listener {

    private static final double PLAYER_HEIGHT = 1.8;
    /** The camera stops this far short of a wall or a piece of furniture between it and the killer. */
    private static final double CLEARANCE = 0.4;
    /** Where on the killer the camera looks, as a share of their height. */
    private static final double AIM = 0.7;
    /** Each move of the camera is drawn over this many ticks, which smooths following the killer tick by tick. */
    private static final int FOLLOW_TICKS = 3;
    /** The action bar fades after a few seconds, so the watching player's hint is sent again this often. */
    private static final int HINT_TICKS = 20;

    private final SternenfrontGame game;
    private final BattlePresentation presentation;
    private final FeelConfig.KillCam settings;
    private final Deployment deployment;
    private final Map<UUID, Shot> shots = new HashMap<>();

    private final class Shot extends BukkitRunnable {
        private final Player viewer;
        private final LivingEntity killer;
        private final ItemDisplay camera;
        private final double health;
        private int age;
        private boolean seen;
        private OptionalInt endsAt = OptionalInt.empty();

        private Shot(Player viewer, LivingEntity killer, double health, ItemDisplay camera) {
            this.viewer = viewer;
            this.killer = killer;
            this.health = health;
            this.camera = camera;
        }

        @Override
        public void run() {
            if (!viewer.isOnline() || game.phase() != GamePhase.INGAME || !deployment.deciding(viewer)) {
                stop(viewer);
                return;
            }
            age++;
            boolean following = endsAt.isEmpty() && age < settings.ticks() && game.onField(killer)
                    && killer.getWorld().equals(camera.getWorld());
            if (following) {
                camera.teleport(spot(killer));
            }
            if (!seen && following && camera.isTrackedBy(viewer) && killer.isTrackedBy(viewer)) {
                seen = true;
                presentation.fadeIn(viewer, () -> { });
            } else if (!seen && (!following || age >= settings.ticks() / 2)) {
                stop(viewer);
                deployment.afterKillCam(viewer, true);
                return;
            }
            if (!following && endsAt.isEmpty()) {
                endsAt = OptionalInt.of(age + settings.driftTicks());
                camera.setTeleportDuration(settings.driftTicks());
                camera.teleport(game.map().overview().clone().add(0, viewer.getEyeHeight(), 0));
            }
            if (endsAt.isPresent() && age >= endsAt.getAsInt()) {
                deployment.afterKillCam(viewer, false);
                stop(viewer);
                return;
            }
            watch();
        }

        /** Onto the camera while the menu is closed, once the client has it. */
        private void watch() {
            if (viewer.getGameMode() != GameMode.SPECTATOR) return;
            if (seen && !camera.equals(viewer.getSpectatorTarget()) && camera.isTrackedBy(viewer)) {
                viewer.setSpectatorTarget(camera);
            }
            if (age % HINT_TICKS == 0) hint();
        }

        /** Who the camera shows and how to get the menu back, for as long as the player watches. */
        private void hint() {
            BlockcraftApi.get().notifications().status(viewer, KillCam.this.hint(viewer, killer, health));
        }
    }

    /**
     * Who killed {@code viewer} with the {@code health} they had left, when the deploy timer ends the shot, and the key
     * that opens the menu again, on a plate as wide as the line. The client names the key, so the plate takes the width
     * of the default binding's name in the client's language.
     */
    Component hint(Player viewer, LivingEntity killer, double health) {
        var messages = game.messages();
        var localized = PaperLanguage.messages(messages, viewer);
        var by = TagResolver.resolver(Placeholder.component("killer", game.nameOf(killer).apply(game.messages(viewer))),
                Formatter.number("health", Math.ceil(health)));
        var wait = Placeholder.component("wait", localized.get("killcam.wait." + deployment.stage(viewer).name().toLowerCase(Locale.ROOT),
                Formatter.number("seconds", deployment.countdown(viewer))));
        var assumed = messages.get("killcam.sneak-key." + (viewer.locale().getLanguage().equals("de") ? "german" : "other"));
        return deployment.overWorld(viewer, localized.get("killcam.watching", by, wait, Placeholder.component("key", Component.keybind("key.sneak"))),
                UiFont.width(localized.get("killcam.watching", by, wait, Placeholder.component("key", assumed))));
    }

    KillCam(SternenfrontGame game, BattlePresentation presentation, FeelConfig.KillCam settings, Deployment deployment) {
        this.game = game;
        this.presentation = presentation;
        this.settings = settings;
        this.deployment = deployment;
        game.plugin().getServer().getPluginManager().registerEvents(this, game.plugin());
    }

    /**
     * Starts the shot of {@code killer}, who had {@code health} left at the kill, and returns where its camera starts,
     * for the player's eyes to be there too.
     */
    Location film(Player viewer, LivingEntity killer, double health) {
        stop(viewer);
        var start = spot(killer);
        var camera = start.getWorld().spawn(start, ItemDisplay.class, display -> {
            display.setPersistent(false);
            display.setVisibleByDefault(false);
            display.setTeleportDuration(FOLLOW_TICKS);
        });
        viewer.showEntity(game.plugin(), camera);
        var shot = new Shot(viewer, killer, health, camera);
        shots.put(viewer.getUniqueId(), shot);
        shot.runTaskTimer(game.plugin(), 1, 1);
        return start;
    }

    boolean filming(Player viewer) {
        return shots.containsKey(viewer.getUniqueId());
    }

    /** Where the camera is, for the player to wait at while their menu covers the shot. */
    Optional<Location> camera(Player viewer) {
        return Optional.ofNullable(shots.get(viewer.getUniqueId())).map(shot -> shot.camera.getLocation());
    }

    /** Ends the shot and removes its camera, at once: the player deploys, leaves or the round ends. */
    void stop(Player viewer) {
        var shot = shots.remove(viewer.getUniqueId());
        if (shot == null) return;
        shot.cancel();
        if (viewer.isOnline() && shot.camera.equals(viewer.getSpectatorTarget())) {
            viewer.setSpectatorTarget(null);
        }
        shot.camera.remove();
    }

    void clear() {
        List.copyOf(shots.values()).forEach(shot -> stop(shot.viewer));
    }

    /**
     * Behind and above the killer's eyes, looking at them, farther from a bigger body, and short of any wall or furniture
     * between: from inside a large model a client would see only its texture.
     */
    private Location spot(LivingEntity killer) {
        var eye = killer.getEyeLocation();
        double size = Math.max(1, killer.getHeight() / PLAYER_HEIGHT);
        var back = eye.getDirection().setY(0);
        back = back.lengthSquared() < 1.0E-4 ? new Vector(0, 0, 1) : back.normalize().multiply(-1);
        var offset = back.multiply(settings.distance() * size).setY(settings.rise() * size);
        double length = offset.length();
        var wall = FurnitureSolids.rayTrace(eye, offset.clone().multiply(1 / length), length);
        double share = wall == null ? 1 : Math.max(0, wall.getHitPosition().distance(eye.toVector()) - CLEARANCE) / length;
        var camera = eye.clone().add(offset.multiply(share));
        var aim = killer.getLocation().add(0, killer.getHeight() * AIM, 0);
        return camera.setDirection(aim.toVector().subtract(camera.toVector()));
    }

    /** Closing the deploy menu during the shot shows the camera behind it. */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player viewer) || !(event.getInventory().getHolder(false) instanceof DeployMenu)
                || event.getReason() == InventoryCloseEvent.Reason.OPEN_NEW || !filming(viewer)) {
            return;
        }
        Tasks.sync(game.plugin(), () -> {
            var shot = shots.get(viewer.getUniqueId());
            if (shot == null || !viewer.isOnline() || !deployment.deciding(viewer) || viewer.getGameMode() == GameMode.SPECTATOR
                    || viewer.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) {
                return;
            }
            viewer.setGameMode(GameMode.SPECTATOR);
            viewer.setAllowFlight(true);
            viewer.setFlying(true);
            shot.watch();
            shot.hint();
        });
    }

    /** Sneaking would leave the camera; during the shot it opens the deploy menu instead. */
    @EventHandler
    public void onStopSpectating(PlayerStopSpectatingEntityEvent event) {
        var viewer = event.getPlayer();
        var shot = shots.get(viewer.getUniqueId());
        if (shot == null || !shot.camera.equals(event.getSpectatorTarget()) || !viewer.isSneaking()
                || viewer.getGameMode() != GameMode.SPECTATOR) {
            return;
        }
        event.setCancelled(true);
        Tasks.sync(game.plugin(), () -> {
            if (viewer.getGameMode() == GameMode.SPECTATOR && filming(viewer)) deployment.openDeploy(viewer);
        });
    }
}

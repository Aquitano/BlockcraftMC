package me.blockcraft.lobby.activity;

import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import me.blockcraft.api.settings.PlayerSettingsLoadedEvent;
import me.blockcraft.api.settings.PlayerSettingChangedEvent;
import me.blockcraft.common.settings.PlayerSetting;
import org.bukkit.event.player.PlayerLocaleChangeEvent;
import org.bukkit.Chunk;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.config.Locations;
import me.blockcraft.api.display.Cards;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.db.Database;
import me.blockcraft.common.message.Messages;
import me.blockcraft.lobby.config.ActivitiesConfig;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

public final class Parkour implements Listener, AutoCloseable {

    private final Plugin plugin;
    private final Locations<String> locations;
    private final ActivitiesConfig config;
    private final Messages messages;
    private final Database db;
    private final Map<UUID, ParkourRun> runs = new HashMap<>();
    private final Set<UUID> returning = new HashSet<>();
    private TextDisplay leaderboard;
    private boolean reading;

    public Parkour(Plugin plugin, Locations<String> locations, ActivitiesConfig config, Messages messages) {
        this.plugin = plugin;
        this.locations = locations;
        this.config = config;
        this.messages = messages;
        db = BlockcraftApi.get().database();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 10L);
        Bukkit.getScheduler().runTaskTimer(plugin, db.quiet().whileActive(this::refresh), 20L, 1200L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedBlock() || event instanceof PlayerTeleportEvent) {
            return;
        }
        var player = event.getPlayer();
        var id = player.getUniqueId();
        if (BlockcraftApi.get().buildMode().isEnabled(player)) {
            cancel(player);
            return;
        }
        var run = runs.get(id);
        if (run != null) {
            var checkpoint = locations.get(reachedKey(run));
            if (checkpoint.filter(point -> point.getWorld().equals(event.getTo().getWorld())
                    && event.getTo().getY() < point.getY() - config.fallBelow()).isPresent()) {
                run.fall();
                event.setCancelled(true);
                returnTo(player, checkpoint.orElseThrow());
                var name = BlockcraftApi.get().realName(player);
                Tasks.async(plugin, () -> db.queryOne("INSERT INTO bc_parkour (player_uuid, name, falls) VALUES (?, ?, 1) "
                        + "ON CONFLICT (player_uuid) DO UPDATE SET name = EXCLUDED.name, falls = bc_parkour.falls + 1 RETURNING falls",
                        row -> row.getInt(1), id, name).orElse(0), falls -> {
                    if (player.isOnline() && falls >= config.perseveranceFalls()) {
                        BlockcraftApi.get().achievements().grant(player, "network", "ausdauer");
                    }
                });
                Sounds.TELEPORT.play(player);
                return;
            }
        }
        if (!Tag.PRESSURE_PLATES.isTagged(event.getTo().getBlock().getType())) {
            return;
        }
        if (at("parkour-start", event.getTo())) {
            if (!ready()) {
                player.sendMessage(PaperLanguage.messages(messages, player).get("parkour.unavailable"));
                return;
            }
            if (run == null && !player.isFlying() && !player.isGliding() && !player.isInsideVehicle()) {
                runs.put(id, new ParkourRun(System.nanoTime()));
                BlockcraftApi.get().flight().set(player, false);
                player.setAllowFlight(false);
                player.sendMessage(PaperLanguage.messages(messages, player).get("parkour.start").append(Component.space())
                        .append(PaperLanguage.messages(messages, player).get("parkour.retry-button").clickEvent(ClickEvent.runCommand("/parkour retry"))));
                Sounds.COUNTDOWN_GO.play(player);
            }
        } else if (run != null && at("checkpoint-" + (run.checkpoint() + 1), event.getTo())
                && run.checkpoint() < config.checkpoints()) {
            run.reach(run.checkpoint() + 1);
            Sounds.NOTIFY.play(player);
        } else if (run != null && at("parkour-finish", event.getTo()) && run.checkpoint() == config.checkpoints()) {
            finish(player, run);
        }
    }

    private void finish(Player player, ParkourRun run) {
        runs.remove(player.getUniqueId());
        long time = run.millis(System.nanoTime());
        var id = player.getUniqueId();
        var name = BlockcraftApi.get().realName(player);
        Tasks.async(plugin, () -> db.queryOne("INSERT INTO bc_parkour (player_uuid, name, best_millis) VALUES (?, ?, ?) "
                + "ON CONFLICT (player_uuid) DO UPDATE SET name = EXCLUDED.name, "
                + "best_millis = LEAST(bc_parkour.best_millis, EXCLUDED.best_millis) RETURNING best_millis",
                row -> row.getLong(1), id, name, time).orElse(time), best -> {
            BlockcraftApi.get().achievements().grant(player, "network", "parkour-finish");
            if (player.isOnline()) {
                player.sendMessage(PaperLanguage.messages(messages, player).get("parkour.finish", Placeholder.unparsed("time", ParkourRun.time(time)),
                        Placeholder.unparsed("best", ParkourRun.time(best))));
                Sounds.WIN.play(player);
            }
            refresh();
        }, () -> {
            if (player.isOnline()) {
                player.sendMessage(PaperLanguage.messages(BlockcraftApi.get().messages(), player).get("operation.failed"));
            }
        });
    }

    private boolean ready() {
        if (locations.get("parkour-finish").isEmpty()) {
            return false;
        }
        for (int i = 1; i <= config.checkpoints(); i++) {
            if (locations.get("checkpoint-" + i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public boolean startsAt(Location location) {
        return at("parkour-start", location);
    }

    public boolean running(Player player) {
        return runs.containsKey(player.getUniqueId());
    }

    /** A run in progress, or a place whose plate belongs to the parkour, keeps the lobby's jump helpers out. */
    public boolean claims(Player player, Location at) {
        return running(player) || at("parkour-start", at) || at("parkour-finish", at);
    }

    public void retry(Player player) {
        var run = runs.get(player.getUniqueId());
        if (run == null) {
            player.sendMessage(PaperLanguage.messages(messages, player).get("parkour.not-running"));
            return;
        }
        var checkpoint = locations.get(reachedKey(run));
        if (checkpoint.isEmpty()) {
            player.sendMessage(PaperLanguage.messages(messages, player).get("parkour.unavailable"));
            return;
        }
        if (returnTo(player, checkpoint.orElseThrow())) {
            Sounds.TELEPORT.play(player);
            player.sendMessage(PaperLanguage.messages(messages, player).get("parkour.retried"));
        } else {
            player.sendMessage(PaperLanguage.messages(messages, player).get("parkour.retry-failed"));
        }
    }

    private boolean returnTo(Player player, Location checkpoint) {
        var id = player.getUniqueId();
        returning.add(id);
        try {
            return player.teleport(checkpoint);
        } finally {
            returning.remove(id);
        }
    }

    private boolean at(String key, Location location) {
        return locations.get(key).filter(point -> point.getWorld().equals(location.getWorld())
                && point.getBlockX() == location.getBlockX() && point.getBlockY() == location.getBlockY()
                && point.getBlockZ() == location.getBlockZ()).isPresent();
    }

    private void tick() {
        for (var id : Set.copyOf(runs.keySet())) {
            var player = Bukkit.getPlayer(id);
            if (player == null) {
                runs.remove(id);
                continue;
            }
            var run = runs.get(id);
            if (player.isFlying() || player.isGliding() || player.isInsideVehicle()
                    || strayed(player.getLocation(), locations.get(reachedKey(run)), locations.get(nextKey(run)), config.leaveDistance())) {
                cancel(player);
                continue;
            }
            BlockcraftApi.get().notifications().status(player, PaperLanguage.messages(messages, player).get("parkour.status",
                    Formatter.number("checkpoint", run.checkpoint()), Formatter.number("total", config.checkpoints()),
                    Placeholder.unparsed("time", ParkourRun.time(run.millis(System.nanoTime())))));
        }
    }

    private static String reachedKey(ParkourRun run) {
        return run.checkpoint() == 0 ? "parkour-start" : "checkpoint-" + run.checkpoint();
    }

    private String nextKey(ParkourRun run) {
        return run.checkpoint() < config.checkpoints() ? "checkpoint-" + (run.checkpoint() + 1) : "parkour-finish";
    }

    /** A player who walked off the course, rather than one still jumping between two checkpoints. */
    static boolean strayed(Location here, Optional<Location> reached, Optional<Location> next, double distance) {
        return Stream.of(reached, next).flatMap(Optional::stream).noneMatch(point -> point.getWorld().equals(here.getWorld())
                && point.distanceSquared(here) <= distance * distance);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (!returning.contains(event.getPlayer().getUniqueId())) {
            cancel(event.getPlayer());
        }
    }

    @EventHandler
    public void onFlight(PlayerToggleFlightEvent event) {
        if (running(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        runs.remove(event.getPlayer().getUniqueId());
    }

    private void cancel(Player player) {
        if (runs.remove(player.getUniqueId()) != null) {
            player.sendMessage(PaperLanguage.messages(messages, player).get("parkour.cancelled"));
        }
    }

    @EventHandler
    public void onChunkSent(PlayerChunkLoadEvent event) {
        var chunk = event.getChunk();
        Tasks.sync(plugin, () -> locations.get("parkour-finish-sign")
                .filter(point -> point.getWorld().equals(chunk.getWorld()) && Chunk.getChunkKey(point) == chunk.getChunkKey())
                .ifPresent(point -> showFinishSign(event.getPlayer())));
    }

    @EventHandler
    public void onSettingsLoaded(PlayerSettingsLoadedEvent event) {
        showFinishSign(event.getPlayer());
    }

    @EventHandler
    public void onLanguageChanged(PlayerSettingChangedEvent event) {
        if (event.setting() == PlayerSetting.LANGUAGE) {
            showFinishSign(event.getPlayer());
        }
    }

    @EventHandler
    public void onLocaleChanged(PlayerLocaleChangeEvent event) {
        Tasks.sync(plugin, () -> showFinishSign(event.getPlayer()));
    }

    private void showFinishSign(Player player) {
        locations.get("parkour-finish-sign").ifPresent(point -> {
            if (player.isOnline() && point.isChunkLoaded() && player.getWorld().equals(point.getWorld())
                    && player.isChunkSent(Chunk.getChunkKey(point)) && point.getBlock().getState() instanceof Sign sign) {
                finishLines(sign, PaperLanguage.messages(messages, player));
                player.sendBlockUpdate(point, sign);
            }
        });
    }

    private static void finishLines(Sign sign, Messages messages) {
        var lines = messages.getLines("parkour.finish-sign");
        for (var side : Side.values()) {
            for (int index = 0; index < 4; index++) {
                sign.getSide(side).line(index, index < lines.size() ? lines.get(index) : Component.empty());
            }
        }
    }

    public void refresh() {
        locations.get("parkour-finish-sign").ifPresent(point -> {
            if (point.getBlock().getState() instanceof Sign sign) {
                finishLines(sign, messages);
                sign.update(false, false);
                Tasks.sync(plugin, () -> point.getWorld().getPlayers().forEach(this::showFinishSign));
            }
        });
        var location = locations.get("parkour-top");
        if (reading || location.isEmpty()) {
            return;
        }
        reading = true;
        Tasks.async(plugin, () -> db.queryList("SELECT player_uuid, name, best_millis FROM bc_parkour "
                + "WHERE best_millis IS NOT NULL ORDER BY best_millis, player_uuid LIMIT 10",
                row -> Map.entry(row.getString("name"), row.getLong("best_millis"))), rows -> {
            reading = false;
            var lines = new ArrayList<Component>();
            lines.add(messages.clientSelected("parkour.top", " / "));
            if (rows.isEmpty()) {
                lines.add(messages.clientSelected("parkour.top-empty", " / "));
            }
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                lines.add(messages.clientSelected("parkour.entry", " / ", Formatter.number("rank", i + 1),
                        Placeholder.unparsed("player", row.getKey()), Placeholder.unparsed("time", ParkourRun.time(row.getValue()))));
            }
            if (leaderboard != null) {
                leaderboard.remove();
            }
            leaderboard = Cards.line(location.orElseThrow(), Component.join(JoinConfiguration.newlines(), lines));
            leaderboard.setPersistent(false);
        }, () -> reading = false);
    }

    @Override
    public void close() {
        if (leaderboard != null) {
            leaderboard.remove();
        }
        runs.clear();
    }
}

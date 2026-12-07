package me.blockcraft.sternenfront.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.game.ShotEvent;
import me.blockcraft.api.pack.HudPanel;
import me.blockcraft.api.pack.HudPanel.Corner;
import me.blockcraft.api.pack.HudPanel.Glyph;
import me.blockcraft.api.pack.HudPanel.Tint;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.api.scene.Scenes;
import me.blockcraft.sternenfront.bot.Bots;
import me.blockcraft.sternenfront.game.MinimapLayout.Mark;
import me.blockcraft.sternenfront.game.MinimapLayout.Member;
import me.blockcraft.sternenfront.game.MinimapLayout.Role;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * One boss bar line per player that carries two panels: the minimap with the squad under it, top-left while a player
 * with the pack is deployed, and their {@link KillFeed}, top-right while it has lines; the pack's text shader moves each
 * into its corner. It redraws every few ticks and sends nothing while nothing on it moved. An enemy shows only for a
 * while after it fired, and only if the player's client draws it at all.
 * <p>
 * The line stays for as long as a player with the pack is in the round, empty while dead or behind a cutscene, so the
 * capture and hero bars below it keep their slots. Its own text, centred like any boss bar's, is a short announcement,
 * under the objective at the chat's size where a subtitle would cross the crosshair. A landing's controls follow it
 * there line by line, since the chat's backing would dim the meters beside it.
 */
final class Minimap implements Listener {

    record Settings(double radius, int updateTicks, int enemyTicks) {

        static Settings from(ConfigurationSection config) {
            return new Settings(Math.clamp(config.getDouble("minimap.radius"), 8, 256), Math.clamp(config.getInt("minimap.update-ticks"), 1, 20),
                    Math.clamp(config.getInt("minimap.enemy-ticks"), 0, 600));
        }
    }

    /**
     * A line under the objective and the width the client draws it at. The server counts that width, except where the
     * client names a key binding itself: there the caller counts the default binding's name.
     */
    record Line(Component text, int width) {
        static final Line NONE = new Line(Component.empty(), 0);

        static Line of(Component text) {
            return new Line(text, UiFont.width(text));
        }
    }

    /** A line of a briefing, and what to do once it is on the screen. */
    private record Briefed(Line line, Runnable shown) { }

    private static final class Panel {
        private final BossBar bar = BossBar.bossBar(Component.empty(), 0, BossBar.Color.PINK, BossBar.Overlay.NOTCHED_20);
        private List<Glyph> drawnMap = List.of();
        private List<Glyph> drawnFeed = List.of();
        private Line announcement = Line.NONE;
        private long announcedUntil;
        private final ArrayDeque<Briefed> briefing = new ArrayDeque<>();
        private int briefingTicks;
        /** Whether the line shown is one of the briefing's, which is for a player on the field alone. */
        private boolean briefed;
        /** Whether the line shown is a notice, which any later line may replace and which is for a player on the field alone. */
        private boolean notice;
        private Line drawnAnnouncement = Line.NONE;
        private boolean shown;
    }

    private final SternenfrontGame game;
    private final Settings settings;
    private final Map<UUID, Panel> panels = new HashMap<>();
    private final Map<UUID, Long> shots = new HashMap<>();
    private final Map<Messages, Map<Integer, String>> botNames = new HashMap<>();
    private final Map<Messages, String> squadHeadings = new HashMap<>();

    Minimap(SternenfrontGame game, Settings settings) {
        this.game = game;
        this.settings = settings;
        Bukkit.getPluginManager().registerEvents(this, game.plugin());
    }

    @EventHandler
    public void onShot(ShotEvent event) {
        shots.put(event.shooter().getUniqueId(), game.tick());
    }

    void tick(long tick) {
        if (tick % settings.updateTicks() != 0) {
            return;
        }
        var field = game.combatants();
        for (var player : Bukkit.getOnlinePlayers()) {
            if (!game.isPlaying(player) || !BlockcraftApi.get().resourcePack().applied(player)) {
                hide(player);
                continue;
            }
            boolean seen = !Scenes.isViewing(player);
            var map = seen && game.onField(player) ? map(player, field, tick) : List.<Glyph>of();
            var feed = seen ? KillFeed.layout(game.killFeed().live(player.getUniqueId(), tick), player.getName(), tick) : List.<Glyph>of();
            draw(player, map, feed, tick);
        }
    }

    /** {@code line} under the objective for {@code ticks}, in place of the one before; false for a player without this line. */
    boolean announce(Player player, Component line, int ticks) {
        var panel = panels.get(player.getUniqueId());
        if (panel == null || !panel.shown) {
            return false;
        }
        panel.announcement = Line.of(line);
        panel.briefed = false;
        panel.notice = false;
        panel.announcedUntil = game.tick() + ticks;
        draw(player, panel.drawnMap, panel.drawnFeed, game.tick());
        return true;
    }

    /**
     * {@code line} like {@link #announce}, but only for a player on the field and where no announcement or briefing has
     * the line now or waits for it; false where it was dropped.
     */
    boolean notice(Player player, Component line, int ticks) {
        var panel = panels.get(player.getUniqueId());
        long tick = game.tick();
        if (panel == null || !panel.shown || !game.onField(player) || !panel.briefing.isEmpty()
                || tick < panel.announcedUntil && !panel.notice) {
            return false;
        }
        panel.announcement = Line.of(line);
        panel.briefed = false;
        panel.notice = true;
        panel.announcedUntil = tick + ticks;
        draw(player, panel.drawnMap, panel.drawnFeed, tick);
        return true;
    }

    /**
     * {@code lines} under the objective one after another, each for {@code ticks}, from when the line there now is
     * over, for as long as the player stays on the field; false for a player without this line. {@code shown} runs once
     * the last of them is on the screen.
     */
    boolean brief(Player player, List<Line> lines, int ticks, Runnable shown) {
        var panel = panels.get(player.getUniqueId());
        if (panel == null || !panel.shown) {
            return false;
        }
        for (int index = 0; index < lines.size(); index++) {
            panel.briefing.add(new Briefed(lines.get(index), index == lines.size() - 1 ? shown : () -> { }));
        }
        panel.briefingTicks = ticks;
        return true;
    }

    /**
     * The client stacks boss bars in the order they arrive, and this line takes a slot like any other. It goes after the
     * objective line, which may arrive later, and the capture and hero bars go after it.
     */
    void restack(Player viewer) {
        var panel = panels.get(viewer.getUniqueId());
        if (panel != null && panel.shown) {
            viewer.hideBossBar(panel.bar);
            viewer.showBossBar(panel.bar);
            restackBelow(viewer);
        }
    }

    private void restackBelow(Player viewer) {
        game.posts().restack(viewer);
        game.heroes().restack(viewer);
    }

    private List<Glyph> map(Player viewer, List<LivingEntity> field, long tick) {
        var side = game.factionOf(viewer).orElseThrow();
        var here = viewer.getLocation();
        var view = new MinimapLayout.View(here.getX(), here.getZ(), settings.radius());
        var glyphs = new ArrayList<>(MinimapLayout.disc());
        game.map().headquarters().forEach((faction, headquarters) -> {
            var centre = headquarters.zone().getCenter();
            view.inside(centre.getX(), centre.getZ()).ifPresent(pixel -> glyphs.add(MinimapLayout.mark(Mark.HEADQUARTERS, pixel, Tint.of(faction.text()))));
        });
        // Posts on one bearing share the rim with nearer ones, and the nearer badge goes on top.
        var farthestFirst = game.posts().indices().stream()
                .sorted(Comparator.comparingDouble((Integer index) -> -across(game.map().posts().get(index).center(), here))).toList();
        for (int index : farthestFirst) {
            var centre = game.map().posts().get(index).center();
            glyphs.add(MinimapLayout.badge(PostBadge.of(game.posts(), index, tick),
                    view.clamped(centre.getX(), centre.getZ(), MinimapLayout.BADGE_REACH),
                    game.posts().owner(index).map(Faction::text).map(Tint::of).orElse(Tint.WHITE)));
        }
        game.deployment().postToHeadFor(viewer).ifPresent(target -> {
            var centre = game.map().posts().get(target).center();
            glyphs.add(MinimapLayout.target(view.clamped(centre.getX(), centre.getZ(), MinimapLayout.BADGE_REACH)));
        });
        var squadmates = game.bots().squadmates(viewer);
        var squadPlayers = game.bots().squadPlayers(viewer);
        var squad = new HashSet<>(squadPlayers);
        squadmates.forEach(mate -> mate.body().ifPresent(body -> squad.add(body.getUniqueId())));
        var enemies = new ArrayList<Glyph>();
        var squadDots = new ArrayList<Glyph>();
        for (var actor : field) {
            if (actor.equals(viewer) || !actor.getWorld().equals(here.getWorld()) || !visible(viewer, actor)) {
                continue;
            }
            var faction = game.factionOf(actor);
            if (faction.isEmpty()) {
                continue;
            }
            boolean ally = faction.get() == side;
            var shot = shots.get(actor.getUniqueId());
            if (!ally && (shot == null || tick - shot > settings.enemyTicks())) {
                continue;
            }
            var at = actor.getLocation();
            view.inside(at.getX(), at.getZ()).ifPresent(pixel -> {
                if (!ally) {
                    enemies.add(MinimapLayout.mark(Mark.ENEMY, pixel, Tint.of(faction.get().text())));
                } else if (squad.contains(actor.getUniqueId())) {
                    squadDots.add(MinimapLayout.mark(Mark.SQUADMATE, pixel, Tint.GOLD));
                } else {
                    glyphs.add(MinimapLayout.mark(Mark.ALLY, pixel, Tint.of(side.text())));
                }
            });
        }
        glyphs.addAll(squadDots);
        glyphs.addAll(enemies);
        glyphs.add(MinimapLayout.arrow(here.getYaw()));
        var localized = game.messages(viewer);
        var heading = squadHeadings.computeIfAbsent(localized, catalog ->
                PlainTextComponentSerializer.plainText().serialize(catalog.get("minimap.squad")));
        glyphs.addAll(MinimapLayout.list(heading, members(viewer, side, squadPlayers, squadmates, localized)));
        return glyphs;
    }

    private void draw(Player viewer, List<Glyph> map, List<Glyph> feed, long tick) {
        var panel = panels.computeIfAbsent(viewer.getUniqueId(), ignored -> new Panel());
        if (!game.onField(viewer)) {
            panel.briefing.clear();
            if (panel.briefed || panel.notice) panel.announcedUntil = tick;
        } else if ((tick >= panel.announcedUntil || panel.notice) && !panel.briefing.isEmpty()) {
            var next = panel.briefing.poll();
            panel.announcement = next.line();
            panel.briefed = true;
            panel.notice = false;
            next.shown().run();
            panel.announcedUntil = tick + panel.briefingTicks;
        }
        var announcement = tick < panel.announcedUntil && !Scenes.isViewing(viewer) ? panel.announcement : Line.NONE;
        if (!map.equals(panel.drawnMap) || !feed.equals(panel.drawnFeed) || !announcement.equals(panel.drawnAnnouncement)) {
            panel.drawnMap = List.copyOf(map);
            panel.drawnFeed = List.copyOf(feed);
            panel.drawnAnnouncement = announcement;
            var corners = MinimapLayout.render(map).append(HudPanel.render(Corner.TOP_RIGHT, MinimapLayout.FONT, feed));
            panel.bar.name(announcement.equals(Line.NONE) ? corners
                    : UiFont.centredOn(UiFont.measured(announcement.text()), announcement.width(), corners));
        }
        if (!panel.shown) {
            viewer.showBossBar(panel.bar);
            panel.shown = true;
            restackBelow(viewer);
        }
    }

    private static double across(Location at, Location here) {
        return Math.hypot(at.getX() - here.getX(), at.getZ() - here.getZ());
    }

    /** Never more than the player's client draws: no vanished staff, and nobody it was told to hide. */
    private boolean visible(Player viewer, LivingEntity actor) {
        return !(actor instanceof Player player && BlockcraftApi.get().isVanished(player)) && viewer.canSee(game.drawnAs(viewer, actor));
    }

    private List<Member> members(Player viewer, Faction side, List<UUID> squadPlayers, List<Bots.Squadmate> squadmates, Messages localized) {
        var members = new ArrayList<Member>();
        members.add(new Member(viewer.getName(), role(viewer), Tint.WHITE, true));
        squadPlayers.stream().map(Bukkit::getPlayer).filter(Objects::nonNull).sorted(Comparator.comparing(Player::getName))
                .forEach(player -> members.add(new Member(player.getName(), role(player), Tint.GOLD, game.onField(player))));
        squadmates.forEach(mate -> members.add(new Member(botName(side, mate, localized), Role.of(mate.role()), Tint.GOLD, mate.body().isPresent())));
        return members;
    }

    private Role role(Player player) {
        return game.heroOf(player).isPresent() ? Role.HERO : Role.of(game.fighter(player).combatClass());
    }

    String botName(Faction side, Bots.Squadmate mate) {
        return botName(side, mate, game.messages());
    }

    private String botName(Faction side, Bots.Squadmate mate, Messages messages) {
        return botNames.computeIfAbsent(messages, ignored -> new HashMap<>())
                .computeIfAbsent(mate.number(), number -> PlainTextComponentSerializer.plainText().serialize(
                messages.get("minimap.bot." + side.key() + "." + mate.role().key(), Formatter.number("number", number))));
    }

    private void hide(Player player) {
        var panel = panels.get(player.getUniqueId());
        if (panel != null && panel.shown) {
            player.hideBossBar(panel.bar);
            panel.shown = false;
        }
    }

    void forget(Player player) {
        hide(player);
        panels.remove(player.getUniqueId());
        shots.remove(player.getUniqueId());
    }

    void clear() {
        Bukkit.getOnlinePlayers().forEach(this::hide);
        panels.clear();
        shots.clear();
        botNames.clear();
    }
}

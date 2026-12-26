package me.blockcraft.api.achievement;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.cosmetic.ChatTagChoice;
import me.blockcraft.api.cosmetic.CosmeticReward;
import me.blockcraft.api.game.PlayerTotals;
import me.blockcraft.api.game.Stats;
import me.blockcraft.api.game.StatsTable;
import me.blockcraft.api.menu.AchievementsMenu;
import me.blockcraft.api.notification.Notifications;
import me.blockcraft.api.shop.Unlocks;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.PlayerTasks;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.xp.LevelUpEvent;
import me.blockcraft.api.xp.Xp;
import me.blockcraft.api.xp.XpLoadedEvent;
import me.blockcraft.common.config.YamlFile;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The achievement catalog and what earns an entry of it. A game's entries are judged on its stats table after
 * every round, the network's on the level after every level-up, and a moment whenever the code that saw it calls
 * {@link #grant}; whatever is reached and not yet owned becomes one {@code achievement.<game>.<name>} unlock, pays
 * its XP and is announced to the player. Every read of the totals runs off the main thread.
 */
public final class Achievements implements Listener {

    /** Where a player stands on every entry: the totals the catalog counts and what they own already. */
    public record Snapshot(Map<String, Stats> stats, int level, Set<String> owned) {

        public long current(Achievement achievement) {
            return achievement.metric().of(stats.getOrDefault(achievement.game(), Stats.EMPTY), level);
        }

        public boolean owns(Achievement achievement) {
            return owned.contains(achievement.item());
        }
    }

    private record Target(Player player, int level) {
    }

    private record Rewards(List<Achievement> achievements, List<CosmeticReward> cosmetics) {

        List<String> items() {
            return Stream.concat(achievements.stream().map(Achievement::item), cosmetics.stream().map(CosmeticReward::item)).toList();
        }

        Rewards only(Set<String> items) {
            return new Rewards(achievements.stream().filter(achievement -> items.contains(achievement.item())).toList(),
                    cosmetics.stream().filter(reward -> items.contains(reward.item())).toList());
        }

        boolean isEmpty() {
            return achievements.isEmpty() && cosmetics.isEmpty();
        }
    }

    private record Loaded(Snapshot snapshot, Set<String> sectionOwned) {
    }

    private static final Title.Times TIMES = Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(2), Duration.ofMillis(500));

    private final Plugin plugin;
    private final List<Achievement> catalog;
    private final PlayerTotals totals;
    private final Map<String, StatsTable> games;
    private final Unlocks unlocks;
    private final Xp xp;
    private final Messages messages;
    private final PlayerTasks playerTasks;
    private final Notifications notifications;
    private Optional<AchievementSection> section = Optional.empty();

    public Achievements(Plugin plugin, List<Achievement> catalog, PlayerTotals totals, Map<String, StatsTable> games,
                        Unlocks unlocks, Xp xp, Messages messages, PlayerTasks playerTasks, Notifications notifications) {
        this.plugin = plugin;
        this.catalog = List.copyOf(catalog);
        this.totals = totals;
        this.games = games;
        this.unlocks = unlocks;
        this.xp = xp;
        this.messages = messages;
        this.playerTasks = playerTasks;
        this.notifications = notifications;
    }

    /** {@code achievements.<game>.<name>: {counts, threshold, xp, tag?, cosmetic?}} of config.yml, in file order. */
    public static List<Achievement> parse(Map<String, Object> section) {
        var catalog = new ArrayList<Achievement>();
        section.keySet().forEach(game -> YamlFile.section(section, game).keySet().forEach(name -> {
            var entry = YamlFile.section(YamlFile.section(section, game), name);
            var counts = String.valueOf(entry.get("counts"));
            var metric = Metric.parse(counts).orElseThrow(() ->
                    new IllegalArgumentException("achievements." + game + "." + name + " counts unknown metric " + counts));
            boolean tag = entry.containsKey("tag");
            boolean cosmetic = entry.containsKey("cosmetic");
            if (tag && cosmetic) {
                throw new IllegalArgumentException("Multiple cosmetic rewards for achievements." + game + "." + name);
            }
            if ((tag || cosmetic) && (!game.equals(Achievement.NETWORK) || metric != Metric.LEVEL)) {
                throw new IllegalArgumentException("Cosmetic rewards require a network level achievement: " + game + "." + name);
            }
            Optional<CosmeticReward> reward = Optional.empty();
            if (tag || cosmetic) {
                var item = tag ? ChatTagChoice.ITEM_PREFIX + entry.get("tag") : String.valueOf(entry.get("cosmetic"));
                reward = Optional.of(CosmeticReward.parse(item).orElseThrow(() ->
                        new IllegalArgumentException("Invalid earned cosmetic for achievements." + game + "." + name + ": " + item)));
            }
            catalog.add(new Achievement(game, name, metric, number(entry, "threshold"), number(entry, "xp"), reward));
        }));
        return catalog;
    }

    /** Whatever the totals reach that is not owned yet, in catalog order; the whole judgement, without a database. */
    public static List<Achievement> reached(List<Achievement> catalog, String game, Stats stats, int level, Set<String> owned) {
        return catalog.stream()
                .filter(achievement -> achievement.game().equals(game))
                .filter(achievement -> achievement.reached(achievement.metric().of(stats, level)))
                .filter(achievement -> !owned.contains(achievement.item()))
                .toList();
    }

    public List<Achievement> catalog() {
        return catalog;
    }

    public List<Achievement> levelRewards() {
        return levelRewards(catalog);
    }

    public static List<Achievement> levelRewards(List<Achievement> catalog) {
        return catalog.stream()
                .filter(achievement -> achievement.game().equals(Achievement.NETWORK) && achievement.metric() == Metric.LEVEL)
                .filter(achievement -> achievement.cosmetic().isPresent())
                .sorted(Comparator.comparingInt(Achievement::threshold))
                .toList();
    }

    public static List<CosmeticReward> missingCosmetics(List<Achievement> catalog, int level, Set<String> owned) {
        return levelRewards(catalog).stream()
                .filter(achievement -> achievement.reached(level))
                .flatMap(achievement -> achievement.cosmetic().stream())
                .distinct()
                .filter(reward -> !owned.contains(reward.item()))
                .toList();
    }

    public static Optional<Achievement> nextCosmetic(List<Achievement> catalog, int level) {
        return levelRewards(catalog).stream()
                .filter(achievement -> achievement.threshold() > level)
                .findFirst();
    }

    public Component nextCosmetic(int level, Player viewer) {
        var messages = PaperLanguage.messages(this.messages, viewer);
        return nextCosmetic(catalog, level).map(achievement -> messages.get("level.next-reward",
                Formatter.number("level", achievement.threshold()),
                Placeholder.component("reward", achievement.cosmetic().orElseThrow().name(messages))))
                .orElseGet(() -> messages.get("level.cosmetics-complete"));
    }

    /** The games with entries, in catalog order; {@link Achievement#NETWORK} among them. */
    public Set<String> games() {
        var games = new LinkedHashSet<String>();
        catalog.forEach(achievement -> games.add(achievement.game()));
        return games;
    }

    public List<Achievement> of(String game) {
        return catalog.stream().filter(achievement -> achievement.game().equals(game)).toList();
    }

    /**
     * Earns the moment {@code achievements.<game>.<name>} for the player, once; a name the catalog lacks, or one that
     * counts something other than moments, earns nothing.
     */
    public void grant(Player player, String game, String name) {
        var entry = catalog.stream()
                .filter(achievement -> achievement.isMoment() && achievement.game().equals(game) && achievement.name().equals(name))
                .findFirst();
        if (entry.isEmpty()) {
            plugin.getSLF4JLogger().warn("No moment achievement {}.{} in the catalog", game, name);
            return;
        }
        var achievement = entry.get();
        UUID uuid = player.getUniqueId();
        Tasks.async(plugin, () -> unlocks.unlock(uuid, achievement.item()), fresh -> {
            if (fresh) {
                celebrate(player, List.of(achievement));
            }
        });
    }

    public void afterRound(String game, Collection<? extends Player> participants) {
        evaluate(game, List.copyOf(participants));
    }

    @EventHandler
    public void onLevelUp(LevelUpEvent event) {
        evaluate(Achievement.NETWORK, List.of(event.getPlayer()));
    }

    @EventHandler
    public void onXpLoaded(XpLoadedEvent event) {
        evaluate(Achievement.NETWORK, List.of(event.getPlayer()));
    }

    public void section(AchievementSection section) {
        this.section = Optional.of(section);
    }

    public void clearSection() {
        section = Optional.empty();
    }

    public void open(Player player, Optional<Consumer<Player>> back) {
        var uuid = player.getUniqueId();
        int level = xp.level(player);
        var shown = section;
        var tables = new LinkedHashMap<String, StatsTable>();
        games().forEach(game -> Optional.ofNullable(games.get(game)).ifPresent(table -> tables.put(game, table)));
        var sectionPrefixes = shown.map(AchievementSection::prefixes).orElse(List.of());
        var prefixes = new ArrayList<>(sectionPrefixes);
        prefixes.add(Achievement.ITEM_PREFIX);
        playerTasks.latest(player, () -> {
            var read = totals.of(uuid, tables.values(), prefixes);
            var stats = new LinkedHashMap<String, Stats>();
            tables.forEach((game, table) -> stats.put(game, read.stats(table)));
            return new Loaded(new Snapshot(stats, level, under(read.owned(), List.of(Achievement.ITEM_PREFIX))),
                    under(read.owned(), sectionPrefixes));
        }, loaded -> new AchievementsMenu(this, PaperLanguage.messages(messages, player), loaded.snapshot(),
                shown.map(extra -> extra.rows(player, loaded.sectionOwned())).orElse(List.of()), back).open(player));
    }

    private void evaluate(String game, List<Player> players) {
        if (players.isEmpty() || of(game).isEmpty()) {
            return;
        }
        var table = Optional.ofNullable(games.get(game));
        boolean network = game.equals(Achievement.NETWORK);
        var targets = players.stream().map(player -> new Target(player, xp.level(player))).toList();
        Tasks.async(plugin, () -> {
            var read = totals.of(targets.stream().map(target -> target.player().getUniqueId()).toList(),
                    table.stream().toList(), List.of(network ? "" : Achievement.ITEM_PREFIX));
            var due = new LinkedHashMap<Player, Rewards>();
            targets.forEach(target -> {
                var owner = read.get(target.player().getUniqueId());
                var stats = table.map(owner::stats).orElse(Stats.EMPTY);
                due.put(target.player(), new Rewards(reached(catalog, game, stats, target.level(), owner.owned()),
                        network ? missingCosmetics(catalog, target.level(), owner.owned()) : List.of()));
            });
            var items = new LinkedHashMap<UUID, List<String>>();
            due.forEach((player, rewards) -> items.put(player.getUniqueId(), rewards.items()));
            var fresh = unlocks.unlock(items);
            var unlocked = new LinkedHashMap<Player, Rewards>();
            due.forEach((player, rewards) -> {
                var earned = rewards.only(fresh.getOrDefault(player.getUniqueId(), Set.of()));
                if (!earned.isEmpty()) {
                    unlocked.put(player, earned);
                }
            });
            return unlocked;
        }, unlocked -> unlocked.forEach((player, rewards) -> {
            if (!rewards.achievements().isEmpty()) {
                celebrate(player, rewards.achievements());
            }
            if (plugin.getServer().getPlayer(player.getUniqueId()) == player) {
                var localized = PaperLanguage.messages(messages, player);
                rewards.cosmetics().forEach(reward -> {
                    if (reward instanceof CosmeticReward.Tag(var choice)) {
                        player.sendMessage(localized.get("achievements.tag-unlocked", Placeholder.component("tag", choice.text(localized))));
                    } else {
                        player.sendMessage(localized.get("achievements.cosmetic-unlocked", Placeholder.component("reward", reward.name(localized))));
                    }
                });
            }
        }));
    }

    private void celebrate(Player player, List<Achievement> unlocked) {
        boolean currentSession = plugin.getServer().getPlayer(player.getUniqueId()) == player;
        var localized = currentSession ? PaperLanguage.messages(messages, player) : messages;
        for (var achievement : unlocked) {
            xp.award(player, achievement.xp());
            if (currentSession) {
                player.sendMessage(localized.get("achievements.unlocked",
                        Placeholder.component("name", name(achievement, localized)), Formatter.number("xp", achievement.xp())));
            }
        }
        if (!currentSession) {
            return;
        }
        var last = unlocked.getLast();
        notifications.reward(player,
                Title.title(localized.get("achievements.title"),
                        localized.get("achievements.subtitle", Placeholder.component("name", name(last, localized))), TIMES), Sounds.ACHIEVEMENT);
    }

    public Component name(Achievement achievement, Messages messages) {
        return messages.get("achievements." + achievement.key() + ".name");
    }

    public Component description(Achievement achievement, Messages messages) {
        return messages.get("achievements." + achievement.key() + ".description",
                Formatter.number("level", achievement.threshold()),
                Placeholder.component("reward", achievement.cosmetic().map(reward -> reward.name(messages)).orElse(Component.empty())),
                Placeholder.component("tag", achievement.tag().map(tag -> tag.text(messages)).orElse(Component.empty())));
    }

    private static Set<String> under(Set<String> items, List<String> prefixes) {
        return items.stream().filter(item -> prefixes.stream().anyMatch(item::startsWith)).collect(Collectors.toUnmodifiableSet());
    }

    private static int number(Map<String, Object> entry, String key) {
        return entry.get(key) instanceof Number value ? value.intValue() : 0;
    }
}

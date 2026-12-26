package me.blockcraft.api.menu;

import me.blockcraft.api.dialog.SettingsDialog;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.api.rank.Ranks;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Language;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

final class ProfileMenu extends ProfileScreen {

    ProfileMenu(Profiles profiles, Player viewer, Profiles.Snapshot snapshot, Optional<Consumer<Player>> cosmetics) {
        this(profiles, viewer, snapshot, cosmetics, PaperLanguage.of(viewer));
    }

    private ProfileMenu(Profiles profiles, Player viewer, Profiles.Snapshot snapshot, Optional<Consumer<Player>> cosmetics,
                        Language language) {
        super(profiles.messages().forLanguage(language), language, "profile.title", "profile.title", '\ue000');
        Consumer<Player> openProfile = player -> profiles.open(player, cosmetics);
        var back = Optional.of(openProfile);
        var name = profiles.realNames().of(viewer);
        var group = Ranks.group(viewer);
        var rank = switch (group.toLowerCase(Locale.ROOT)) {
            case "", "default", "spieler", "player" -> plain(messages.get("profile.player-rank"));
            default -> Character.toUpperCase(group.charAt(0)) + group.substring(1);
        };
        var xp = profiles.xp();
        var progress = xp.levels().progress(xp.total(viewer));
        var level = Formatter.number("level", progress.level());
        var coins = Formatter.number("coins", snapshot.coins());
        var head = Items.head(viewer.getUniqueId(), name).name(messages.get("profile.head", Placeholder.unparsed("player", name)))
                .lore(messages.getLines("profile.head-lore", level, coins,
                        Formatter.number("missing", progress.needed() - progress.into()), Formatter.number("next", progress.level() + 1),
                        Placeholder.component("rank", Ranks.prefix(viewer).map(prefix -> prefix.shownTo(viewer)).orElse(Component.text(rank)))))
                .build();
        if (name.equals(viewer.getName())) {
            head.editMeta(SkullMeta.class, skull -> skull.setPlayerProfile(viewer.getPlayerProfile()));
        }
        info(1, head);
        var levelItem = MenuIcon.ACHIEVEMENTS.item().name(messages.get("profile.level", level))
                .lore(messages.getLines("profile.level-lore", Formatter.number("xp", progress.into()),
                        Formatter.number("needed", progress.needed()),
                        Placeholder.component("reward", profiles.achievements().nextCosmetic(progress.level(), viewer)))).build();
        Consumer<Player> progression = player -> profiles.progression(player, back);
        control(4, 5, levelItem, progression);
        control(27, 4, levelItem, progression);
        control(13, 5, Items.of(Material.WRITABLE_BOOK).name(messages.get("profile.statistics"))
                        .lore(messages.get("profile.total-wins", Placeholder.unparsed("value", numbers.format(snapshot.wins()))),
                                messages.get("profile.browse-statistics")).build(),
                player -> new ProfileStatisticsMenu(messages, language, snapshot, name, openProfile).open(player));
        control(22, 5, MenuIcon.ACHIEVEMENTS.item().name(messages.get("profile.achievements"))
                        .lore(messages.get("profile.achievements-lore", Formatter.number("unlocked", snapshot.achievements()),
                                Formatter.number("total", profiles.achievements().catalog().size()))).build(),
                player -> profiles.achievements().open(player, back));
        control(31, 5, MenuIcon.TOOL_SETTINGS.item().name(messages.get("profile.settings"))
                        .lore(messages.get("profile.settings-lore")).build(),
                player -> new SettingsDialog(player, back).open(player));
        Consumer<Player> hub = player -> ProxyMessaging.hub(profiles.plugin(), player);
        var shop = profiles.shop();
        control(36, 4, MenuIcon.TOOL_SHOP.item().name(messages.get("profile.coins", coins))
                        .lore(messages.getLines(shop.isPresent() ? "profile.coins-lore" : "profile.coins-hub-lore")).build(),
                shop.orElse(hub));
        control(40, 5, Items.of(language == Language.GERMAN ? Material.YELLOW_BANNER : Material.BLUE_BANNER)
                        .name(messages.get("profile.language")).lore(messages.get("profile.language-lore")).build(),
                player -> LanguageMenu.open(player, back));

        var destination = cosmetics.isPresent() ? "profile.cosmetics" : "profile.hub";
        shortcut(46, (cosmetics.isPresent() ? MenuIcon.TOOL_COSMETICS : MenuIcon.TOOL_HOME).item()
                .name(messages.get(destination)).lore(messages.get(destination + "-lore")).build(), cosmetics.orElse(hub));
        profiles.recentRound().ifPresent(open -> shortcut(48, MenuIcon.RECAP.item().name(messages.get("profile.recap"))
                .lore(messages.get("profile.recap-lore")).build(), open));
        profiles.advent().ifPresent(open -> shortcut(50, MenuIcon.ADVENT.item().name(messages.get("profile.advent")).build(), open));
        closeButton();

        line(13, 62, fit(name, 58), PAPER);
        line(13, 77, fit(rank, 58), 0x5c5144);
        line(25, 90, fit(plain(messages.get("profile.level-count", level)), 47), PAPER);
        var balance = plain(messages.get("profile.balance", Placeholder.unparsed("value", numbers.format(snapshot.coins()))));
        line(25, 102, width(balance) <= 47 ? balance : number(snapshot.coins(), 47), PAPER);
        line(98, 32, fit(plain(messages.get("profile.level-label")), 69), PAPER);
        line(98, 50, fit(plain(messages.get("profile.statistics")), 69), PAPER);
        line(98, 68, fit(plain(messages.get("profile.achievements")), 69), PAPER);
        line(98, 86, fit(plain(messages.get("profile.settings")), 69), PAPER);
        sprite(82, language == Language.GERMAN ? '\ue003' : '\ue004', 18);
        line(102, 104, fit(plain(messages.get("profile.language-label")), 65), CREAM);
    }
}

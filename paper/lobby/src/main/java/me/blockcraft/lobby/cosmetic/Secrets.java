package me.blockcraft.lobby.cosmetic;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.cosmetic.ChatTag;
import me.blockcraft.api.cosmetic.ChatTagChoice;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.coins.CoinsRepository;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.shop.UnlockRewards;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Finding a secret, however it was found. The first find pays the reward and says how far the player has come; if
 * nobody had found that secret before, the whole network hears it, and the last secret of {@link Secret#forExplorer}
 * also earns the explorer tag. Finding one again only says so.
 */
public final class Secrets {

    private static final long RETRY_TICKS = 200L;
    private static final Title.Times TITLE_TIMES = Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(1), Duration.ofMillis(500));

    private record Found(int balance, int found, boolean first, boolean explorer) {
    }

    private final Plugin plugin;
    private final Messages messages;
    private final int reward;
    private final Map<UUID, Set<Secret>> alreadyFound = new HashMap<>();
    /** One set per session: a write still pending from before a rejoin finds its set replaced and stops. */
    private final Map<UUID, Set<Secret>> searching = new HashMap<>();

    public Secrets(Plugin plugin, Messages messages, int reward) {
        this.plugin = plugin;
        this.messages = messages;
        this.reward = reward;
    }

    /** A secret the player has found since joining is answered from memory: a sign can be clicked as fast as they like. */
    public void find(Player player, Secret secret) {
        find(player, secret, false);
    }

    /** Walking through a place finds its secret once; passing it again says nothing. */
    public void discover(Player player, Secret secret) {
        find(player, secret, true);
    }

    private void find(Player player, Secret secret, boolean quiet) {
        var uuid = player.getUniqueId();
        if (alreadyFound.getOrDefault(uuid, Set.of()).contains(secret)) {
            if (!quiet) {
                player.sendMessage(PaperLanguage.messages(messages, player).get("secrets.already-found"));
            }
            return;
        }
        var pending = searching.computeIfAbsent(uuid, ignored -> EnumSet.noneOf(Secret.class));
        if (!pending.add(secret)) {
            return;
        }
        record(player, secret, quiet, pending, true);
    }

    /**
     * A find cannot be repeated on purpose, so a failed write is tried again for as long as the player stays. Every row
     * of a find commits together, so a retry never meets half of an earlier attempt.
     */
    private void record(Player player, Secret secret, boolean quiet, Set<Secret> pending, boolean firstAttempt) {
        var api = BlockcraftApi.get();
        var uuid = player.getUniqueId();
        var name = api.realName(player);
        Tasks.async(plugin, () -> api.database().transaction(sql -> {
            if (!UnlockRewards.grant(sql, uuid, name, secret.item(), reward)) {
                return Optional.<Found>empty();
            }
            var owned = Set.copyOf(sql.queryList("SELECT item FROM bc_unlocks WHERE player_uuid = ? AND item ^@ ?",
                    row -> row.getString("item"), uuid, Secret.ITEM_PREFIX));
            boolean explorer = Secret.forExplorer().allMatch(each -> owned.contains(each.item()))
                    && UnlockRewards.grant(sql, uuid, name, ChatTagChoice.of(ChatTag.EXPLORER).item(), 0);
            boolean first = sql.update("INSERT INTO bc_secret_firsts (item, player_uuid) VALUES (?, ?) ON CONFLICT DO NOTHING",
                    secret.item(), uuid) > 0;
            return Optional.of(new Found(CoinsRepository.get(sql, uuid), owned.size(), first, explorer));
        }), found -> {
            pending.remove(secret);
            if (searching.get(uuid) != pending) {
                return;
            }
            alreadyFound.computeIfAbsent(uuid, ignored -> EnumSet.noneOf(Secret.class)).add(secret);
            found.ifPresentOrElse(first -> celebrate(player, secret, first), () -> {
                if (!quiet) {
                    player.sendMessage(PaperLanguage.messages(messages, player).get("secrets.already-found"));
                }
            });
        }, () -> {
            if (searching.get(uuid) != pending) {
                return;
            }
            if (firstAttempt) {
                player.sendMessage(PaperLanguage.messages(messages, player).get("secrets.save-retry"));
            }
            Tasks.later(plugin, RETRY_TICKS, () -> {
                if (searching.get(uuid) == pending) {
                    record(player, secret, quiet, pending, false);
                }
            });
        });
    }

    public void forget(Player player) {
        alreadyFound.remove(player.getUniqueId());
        searching.remove(player.getUniqueId());
    }

    private void celebrate(Player player, Secret secret, Found found) {
        var api = BlockcraftApi.get();
        var localized = PaperLanguage.messages(messages, player);
        var coinsResolver = Formatter.number("coins", reward);
        var secretName = Placeholder.component("secret", localized.get(secret.messageKey()));
        api.notifications().reward(player, Title.title(localized.get("secrets.found-title"),
                localized.get("secrets.found-subtitle", coinsResolver), TITLE_TIMES), Sounds.SECRET);
        localized.getLines("secrets.found", coinsResolver, secretName,
                Formatter.number("found", found.found()), Formatter.number("total", Secret.values().length)).forEach(player::sendMessage);
        player.sendMessage(PaperLanguage.messages(messages, player).get("shop.balance", Formatter.number("coins", found.balance())));
        if (found.first()) {
            var english = messages.forLanguage(me.blockcraft.common.message.Language.ENGLISH);
            var finder = Placeholder.unparsed("player", player.getName());
            ProxyMessaging.announce(plugin, player,
                    messages.get("secrets.first-finder", finder, Placeholder.component("secret", messages.get(secret.messageKey()))),
                    english.get("secrets.first-finder", finder, Placeholder.component("secret", english.get(secret.messageKey()))));
        }
        if (found.explorer()) {
            var tag = ChatTagChoice.of(ChatTag.EXPLORER).text(PaperLanguage.messages(api.messages(), player));
            localized.getLines("secrets.explorer", Placeholder.component("tag", tag)).forEach(player::sendMessage);
            Sounds.ACHIEVEMENT.play(player);
        }
    }
}

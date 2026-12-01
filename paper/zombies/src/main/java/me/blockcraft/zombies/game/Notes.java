package me.blockcraft.zombies.game;

import io.papermc.paper.registry.data.dialog.body.DialogBody;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.dialog.Dialogs;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.shop.UnlockRewards;
import me.blockcraft.zombies.arena.ArenaMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * The map's story, one note per room. Between waves a note opens to be read; during a wave it is only filed, for the
 * guide to show later, since nobody can read while fighting. The first read of each note is a secret: an unlock that
 * pays coins.
 */
public final class Notes {

    private static final Title.Times TITLE_TIMES = Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(2), Duration.ofMillis(500));
    private final Messages messages;
    private final Supplier<ArenaMap> arena;
    private final int coins;
    private final UnlockRewards rewards;
    private final Map<UUID, Set<String>> read = new HashMap<>();

    public Notes(Messages messages, Supplier<ArenaMap> arena, int coins) {
        this.messages = messages;
        this.arena = arena;
        this.coins = coins;
        this.rewards = new UnlockRewards(BlockcraftApi.get().database());
    }

    public void read(Player player, ArenaMap.Note note, boolean inWave) {
        var localized = PaperLanguage.messages(messages, player);
        if (inWave) {
            BlockcraftApi.get().notifications().feedback(player, localized.get("note.filed", Placeholder.component("note", name(localized, note.id()))));
        } else {
            Dialogs.show(player, Dialogs.create(title(localized, note.id()), page(localized, note.id()).toList(), List.of(),
                    Dialogs.actions(List.of(), Dialogs.button(PaperLanguage.messages(BlockcraftApi.get().messages(), player).get("menu.close")))));
        }
        var uuid = player.getUniqueId();
        if (!read.computeIfAbsent(uuid, ignored -> new LinkedHashSet<>()).add(note.id())) {
            return;
        }
        var api = BlockcraftApi.get();
        var name = api.realName(player);
        api.playerTasks().write(player, () -> {
            if (!rewards.grant(uuid, name, note.item(), coins)) {
                return OptionalLong.empty();
            }
            var owned = api.unlocks().owned(uuid, ArenaMap.Note.ITEM_PREFIX);
            return OptionalLong.of(arena.get().notes().stream().filter(each -> owned.contains(each.item())).count());
        }, found -> found.ifPresent(count -> celebrate(player, note, count)), failed -> forget(failed, note));
    }

    /** Every note {@code player} has read, in the order found, each under its title. */
    public List<DialogBody> pages(Player player) {
        var localized = PaperLanguage.messages(messages, player);
        return read.getOrDefault(player.getUniqueId(), Set.of()).stream()
                .flatMap(id -> Stream.concat(Stream.of(DialogBody.plainMessage(title(localized, id))), page(localized, id))).toList();
    }

    private static Component name(Messages messages, String id) {
        return messages.get("note." + id + ".name");
    }

    private static Component title(Messages messages, String id) {
        return messages.get("note.title", Placeholder.component("note", name(messages, id)));
    }

    private static Stream<DialogBody> page(Messages messages, String id) {
        return messages.getLines("note." + id + ".body").stream().map(DialogBody::plainMessage);
    }

    public void forget(Player player) {
        read.remove(player.getUniqueId());
    }

    private void forget(Player player, ArenaMap.Note note) {
        read.getOrDefault(player.getUniqueId(), new HashSet<>()).remove(note.id());
    }

    private void celebrate(Player player, ArenaMap.Note note, long found) {
        var localized = PaperLanguage.messages(messages, player);
        var tags = TagResolver.resolver(Formatter.number("coins", coins), Formatter.number("found", found),
                Formatter.number("total", arena.get().notes().size()),
                Placeholder.component("note", localized.get("note." + note.id() + ".name")));
        BlockcraftApi.get().notifications().reward(player,
                Title.title(localized.get("note.found-title", tags), localized.get("note.found-subtitle", tags), TITLE_TIMES), Sounds.SECRET);
        player.sendMessage(localized.get("note.found", tags));
    }
}

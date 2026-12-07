package me.blockcraft.zombies.game;

import me.blockcraft.common.message.Messages;
import me.blockcraft.api.settings.PaperLanguage;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import me.blockcraft.api.dialog.Dialogs;
import me.blockcraft.api.sound.Sounds;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The boons offered between waves: each fighter picks one of a few in a dialog, which a click in chat opens again after
 * it was closed, or chance picks when the wave starts.
 */
final class BoonPicks {

    private static final ClickCallback.Options REOPEN = ClickCallback.Options.builder().uses(ClickCallback.UNLIMITED_USES).build();
    private final ZombiesGame game;
    private final Map<UUID, List<Boon>> offered = new HashMap<>();

    BoonPicks(ZombiesGame game) {
        this.game = game;
    }

    void offer(Player player) {
        var survivor = game.survivor(player);
        var choices = new ArrayList<>(Arrays.stream(Boon.values()).filter(boon -> !survivor.boons().contains(boon)).toList());
        if (choices.isEmpty()) {
            return;
        }
        Collections.shuffle(choices);
        var drawn = List.copyOf(choices.subList(0, Math.min(game.config().boons().choices(), choices.size())));
        offered.put(player.getUniqueId(), drawn);
        show(player);
        player.sendMessage(game.messages(player).get("boon.reopen").clickEvent(ClickEvent.callback(audience -> {
            if (audience instanceof Player viewer) {
                show(viewer);
            }
        }, REOPEN)));
        Sounds.NOTIFY.play(player);
    }

    private void show(Player player) {
        var drawn = offered.get(player.getUniqueId());
        if (drawn == null) {
            return;
        }
        var messages = game.messages(player);
        var body = drawn.stream().map(boon -> DialogBody.plainMessage(messages.get("boon.choice",
                Placeholder.component("boon", name(messages, boon)), Placeholder.component("line", messages.get("boon." + boon.key() + ".line"))))).toList();
        var buttons = drawn.stream().map(boon -> Dialogs.button(name(messages, boon), viewer -> {
            if (offered.get(viewer.getUniqueId()) == drawn) {
                pick(viewer, boon);
            }
        })).toList();
        Dialogs.show(player, Dialogs.create(messages.get("boon.title"), body, List.of(),
                Dialogs.actions(buttons, Dialogs.button(messages.get("boon.later")))),
                () -> offered.get(player.getUniqueId()) == drawn);
    }

    /** Whoever has not picked yet gets one of their boons by chance. */
    void settle() {
        for (var entry : List.copyOf(offered.entrySet())) {
            var player = Bukkit.getPlayer(entry.getKey());
            if (player == null || game.survivor(player) == null) {
                offered.remove(entry.getKey());
                continue;
            }
            player.closeDialog();
            pick(player, chance(entry.getValue()));
        }
    }

    void forget(Player player) {
        offered.remove(player.getUniqueId());
    }

    private void pick(Player player, Boon boon) {
        var drawn = offered.remove(player.getUniqueId());
        var survivor = game.survivor(player);
        if (drawn == null || !drawn.contains(boon) || survivor == null) {
            return;
        }
        survivor.boons().add(boon);
        game.applyHealth(player);
        PaperLanguage.broadcast(language -> {
            var localized = game.messages().forLanguage(language);
            return localized.get("boon.picked", Placeholder.unparsed("player", player.getName()),
                    Placeholder.component("boon", name(localized, boon)));
        });
        Sounds.LEVEL_UP.play(player);
    }

    private static Component name(Messages messages, Boon boon) {
        return messages.get("boon." + boon.key() + ".name");
    }

    private static Boon chance(List<Boon> drawn) {
        return drawn.get(ThreadLocalRandom.current().nextInt(drawn.size()));
    }
}

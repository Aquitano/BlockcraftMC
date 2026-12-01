package me.blockcraft.core.listener;

import io.papermc.paper.event.player.AsyncChatEvent;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.DurationText;
import me.blockcraft.common.moderation.Punishment;
import me.blockcraft.common.moderation.PunishmentRepository;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;


/**
 * Blocks chat for players with an active proxy mute; the event is already async, so the lookup may block.
 * When the database cannot answer, the message is held back rather than let a muted player through.
 */
public final class MuteListener implements Listener {

    private final Plugin plugin;
    private final PunishmentRepository punishments;
    private final Messages messages;

    public MuteListener(Plugin plugin, PunishmentRepository punishments, Messages messages) {
        this.plugin = plugin;
        this.punishments = punishments;
        this.messages = messages;
    }

    @EventHandler(ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        var localized = PaperLanguage.messages(messages, event.getPlayer());
        try {
            punishments.activeMute(event.getPlayer().getUniqueId()).ifPresent(mute -> ChatRefusal.refuse(plugin, event,
                    localized.getLines("mute.blocked",
                            Placeholder.unparsed("reason", mute.reason()),
                            Placeholder.component("remaining", remaining(localized, mute)))));
        } catch (DatabaseException e) {
            plugin.getSLF4JLogger().error("Could not check {} for a mute, holding the message back", event.getPlayer().getName(), e);
            ChatRefusal.refuse(plugin, event, localized.get("mute.check-failed"));
        }
    }

    private static Component remaining(Messages messages, Punishment mute) {
        return mute.remaining()
                .map(left -> messages.get("duration.remaining", Placeholder.unparsed("time", new DurationText(messages).format(left))))
                .orElseGet(() -> messages.get("duration.permanent"));
    }
}

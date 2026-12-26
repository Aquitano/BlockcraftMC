package me.blockcraft.core.listener;

import io.papermc.paper.event.player.AsyncChatEvent;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.common.chat.ChatFilter;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.AdLogRepository;
import me.blockcraft.core.nick.Nicks;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * Word and advertisement filter. Both drop the message and tell the staff on the whole network through the proxy;
 * advertisements are also logged for /werbung. The term list is loose on purpose (it catches obfuscated addresses),
 * so nothing is punished automatically; staff decide with /warn and /strafe.
 */
public final class ChatFilterListener implements Listener {

    private final Plugin plugin;
    private final ChatFilter filter;
    private final String serverName;
    private final AdLogRepository adLog;
    private final Messages messages;
    private final Nicks nicks;

    public ChatFilterListener(Plugin plugin, ChatFilter filter, String serverName, AdLogRepository adLog, Messages messages, Nicks nicks) {
        this.plugin = plugin;
        this.filter = filter;
        this.serverName = serverName;
        this.adLog = adLog;
        this.messages = messages;
        this.nicks = nicks;
    }

    @EventHandler(ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        var player = event.getPlayer();
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        boolean coloured = ChatFormatListener.rendersColourCodes(player, nicks);
        if (!player.hasPermission(ChatPermissions.WORDS_BYPASS) && filter.hasBlockedWord(text, coloured)) {
            ChatRefusal.refuse(plugin, event, PaperLanguage.messages(messages, event.getPlayer()).get("chat.word-filtered"));
            notifyStaff(player, text);
            return;
        }
        if (!player.hasPermission(ChatPermissions.ADS_BYPASS) && filter.isAdvertisement(text, coloured)) {
            ChatRefusal.refuse(plugin, event, PaperLanguage.messages(messages, event.getPlayer()).getLines("chat.ad-filtered"));
            notifyStaff(player, text);
            adLog.add(player.getUniqueId(), serverName, text);
        }
    }

    /** The notice carries its follow-ups: the three are proxy commands, so the staff's click runs them anywhere. */
    private void notifyStaff(Player player, String text) {
        ProxyMessaging.notifyStaff(plugin, player, ChatPermissions.FILTER_NOTIFY,
                language -> notice(messages.forLanguage(language), player.getName(), text));
    }

    private Component notice(Messages messages, String player, String text) {
        var name = Placeholder.unparsed("player", player);
        return messages.get("chat.filtered-notify", name,
                        Placeholder.unparsed("message", text),
                        Placeholder.unparsed("server", serverName))
                .append(action(messages, "goto", name, ClickEvent.runCommand("/goto " + player)))
                .append(action(messages, "tempmute", name, ClickEvent.suggestCommand("/tempmute " + player + " ")))
                .append(action(messages, "strafe", name, ClickEvent.suggestCommand("/strafe " + player + " ")));
    }

    private static Component action(Messages messages, String key, TagResolver name, ClickEvent<?> click) {
        return Component.space().append(messages.get("chat.actions." + key)
                .clickEvent(click)
                .hoverEvent(HoverEvent.showText(messages.get("chat.actions." + key + "-hover", name))));
    }
}

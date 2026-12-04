package me.blockcraft.api.settings;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.settings.PlayerSetting;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.server.BroadcastMessageEvent;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.function.Function;

public final class PaperLanguage {

    private PaperLanguage() {
    }

    public static Language of(Player player) {
        return Language.resolve(BlockcraftApi.get().settings().get(player, PlayerSetting.LANGUAGE), player.locale());
    }

    public static Messages messages(Messages catalog, Audience viewer) {
        return catalog.hasEnglish() && viewer instanceof Player player ? catalog.forLanguage(of(player)) : catalog;
    }

    public static void broadcast(Function<Language, Component> render) {
        var recipients = new HashSet<CommandSender>();
        for (var subscription : Bukkit.getPluginManager().getPermissionSubscriptions(Server.BROADCAST_CHANNEL_USERS)) {
            if (subscription instanceof CommandSender sender && sender.hasPermission(Server.BROADCAST_CHANNEL_USERS)) {
                recipients.add(sender);
            }
        }
        var original = render.apply(Language.GERMAN);
        var event = new BroadcastMessageEvent(!Bukkit.isPrimaryThread(), original, recipients);
        if (!event.callEvent()) {
            return;
        }
        var localized = new EnumMap<Language, Component>(Language.class);
        localized.put(Language.GERMAN, original);
        for (var sender : event.getRecipients()) {
            var language = sender instanceof Player player ? of(player) : Language.GERMAN;
            sender.sendMessage(event.message().equals(original) ? localized.computeIfAbsent(language, render) : event.message());
        }
    }
}

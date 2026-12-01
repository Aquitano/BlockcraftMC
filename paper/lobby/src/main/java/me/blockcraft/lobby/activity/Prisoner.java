package me.blockcraft.lobby.activity;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.config.Locations;
import me.blockcraft.api.display.Figures;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.common.message.Messages;
import me.blockcraft.lobby.ChatTalk;
import me.blockcraft.lobby.SpotEntities;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** The prisoner in the castle's dungeon, at the map's {@code prisoner} spot: he complains to whoever visits him. */
public final class Prisoner implements AutoCloseable {

    private static final String SPOT = "prisoner";

    private final Locations<String> locations;
    private final Messages messages;
    private final SpotEntities.Group<String> prisoner;

    public Prisoner(SpotEntities entities, Locations<String> locations, Messages messages) {
        this.locations = locations;
        this.messages = messages;
        prisoner = entities.group((player, spot) -> {
            Sounds.CHAINS.play(player);
            player.sendMessage(says(player, "prisoner.talk"));
        }, (player, spot) -> player.sendMessage(says(player, "prisoner.hurt")));
        refresh();
    }

    public void refresh() {
        close();
        locations.get(SPOT).ifPresent(cell -> prisoner.add(SPOT, cell, Figures.localized(cell, Skins.PRISONER, language -> messages.forLanguage(language).get("prisoner.name"))));
    }

    private Component says(Player player, String lines) {
        var localized = PaperLanguage.messages(messages, player);
        return ChatTalk.says(localized, localized.get("prisoner.name"), localized.pick(lines));
    }

    @Override
    public void close() {
        prisoner.close();
    }
}

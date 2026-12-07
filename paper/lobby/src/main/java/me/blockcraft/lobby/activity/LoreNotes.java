package me.blockcraft.lobby.activity;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.config.Locations;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.message.Messages;
import me.blockcraft.lobby.SpotEntities;
import me.blockcraft.common.shop.UnlockRewards;
import me.blockcraft.lobby.config.LoreNoteConfig;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Notes and books the lobby's builders left lying about, at the map's {@code note-<key>} spots: a click opens one as
 * a book, its pages from {@code lore.<key>.pages}. The first read is an unlock, {@code lobby.lore.<key>}, that pays
 * {@code reward} coins, and the secrets menu lists every note found so far to read again.
 */
public final class LoreNotes implements Listener, AutoCloseable {

    public static final String ITEM_PREFIX = "lobby.lore.";

    private final Plugin plugin;
    private final Locations<String> spots;
    private final LoreNoteConfig config;
    private final Messages messages;
    private final UnlockRewards rewards;
    private final SpotEntities.Group<String> lying;
    private final Set<UUID> busy = new HashSet<>();

    public LoreNotes(Plugin plugin, SpotEntities entities, Locations<String> spots, LoreNoteConfig config, Messages messages) {
        this.plugin = plugin;
        lying = entities.group(this::find);
        this.spots = spots;
        this.config = config;
        this.messages = messages;
        this.rewards = new UnlockRewards(BlockcraftApi.get().database());
        refresh();
    }

    public static String spot(String note) {
        return "note-" + note;
    }

    public List<String> keys() {
        return List.copyOf(config.notes().keySet());
    }

    public List<String> spots() {
        return keys().stream().map(LoreNotes::spot).toList();
    }

    public static String item(String note) {
        return ITEM_PREFIX + note;
    }

    public void refresh() {
        close();
        config.notes().forEach((key, material) -> spots.get(spot(key)).ifPresent(spot -> {
            var note = LyingItem.place(spot, ItemStack.of(material));
            lying.add(key, spot, note.display(), note.box());
        }));
    }

    /** The note as the achievements menu shows it: its title on the item it lies as once found, a question mark before. */
    public ItemStack icon(Player viewer, String note, boolean found) {
        var messages = PaperLanguage.messages(this.messages, viewer);
        return found
                ? Items.of(config.notes().getOrDefault(note, Material.PAPER)).name(messages.get("lore." + note + ".title"))
                        .lore(messages.get("lore.menu-found")).build()
                : Items.of(Material.GRAY_DYE).name(messages.get("lore.menu-unknown")).lore(messages.get("lore.menu-unknown-lore")).build();
    }

    public void read(Player player, String note) {
        var localized = PaperLanguage.messages(messages, player);
        player.openBook(Book.book(localized.get("lore." + note + ".title"), localized.get("lore." + note + ".author"),
                localized.getLines("lore." + note + ".pages")));
    }

    /** Reads the note; the first time, the unlock and its coins are written in one go before the player hears of it. */
    private void find(Player player, String note) {
        read(player, note);
        var id = player.getUniqueId();
        if (!busy.add(id)) {
            return;
        }
        var name = BlockcraftApi.get().realName(player);
        var unlocks = BlockcraftApi.get().unlocks();
        Tasks.async(plugin, () -> rewards.grant(id, name, item(note), config.reward())
                ? Optional.of(unlocks.owned(id, ITEM_PREFIX).size()) : Optional.<Integer>empty(), found -> {
            busy.remove(id);
            if (!player.isOnline()) {
                return;
            }
            found.ifPresent(count -> {
                Sounds.SECRET.play(player);
                var localized = PaperLanguage.messages(messages, player);
                player.sendMessage(localized.get("lore.found", Placeholder.component("note", localized.get("lore." + note + ".title")),
                        Formatter.number("found", count), Formatter.number("total", config.notes().size()),
                        Formatter.number("coins", config.reward())));
            });
        }, () -> busy.remove(id));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        busy.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public void close() {
        lying.close();
    }
}

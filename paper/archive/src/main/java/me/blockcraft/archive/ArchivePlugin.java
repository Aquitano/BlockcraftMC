package me.blockcraft.archive;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import me.blockcraft.api.config.BundledDefaults;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.command.CommandRegistry;
import me.blockcraft.api.world.WorldProtection;
import me.blockcraft.archive.command.ArchiveSetup;
import me.blockcraft.archive.command.NoteCommand;
import me.blockcraft.archive.exhibit.ExhibitPool;
import me.blockcraft.archive.exhibit.ExhibitWorlds;
import me.blockcraft.archive.hall.EntranceHall;
import me.blockcraft.archive.menu.ArchiveMenus;
import me.blockcraft.archive.note.NoteRepository;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The Zeitkapsel: old maps of earlier servers to walk and fly through, checkpoints to jump between and notes staff
 * left for later visitors. There is nothing to win; the whole server keeps the rules of a game's waiting lobby.
 */
public final class ArchivePlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        BundledDefaults.apply(this);
        var config = ArchiveConfig.from(getConfig());
        var api = BlockcraftApi.get();
        var messages = Messages.load(getDataPath(), () -> getResource("messages.yml"), () -> getResource("messages.en.yml"), api.tags());
        var notes = new NoteRepository(api.database());
        notes.createTable();

        var pool = new ExhibitPool(config.exhibits(), getSLF4JLogger());
        var worlds = new ExhibitWorlds(this, pool, notes, messages, config.unloadAfter());
        var hall = EntranceHall.build(language -> messages.forLanguage(language).get("hall.welcome"));
        var menus = new ArchiveMenus(messages, pool, worlds, notes, hall, config);
        var hotbar = new ArchiveHotbar(this, messages, menus,
                player -> NoteCommand.write(player, messages, worlds, notes, config.noteMaxLength()));
        api.presence().maxPlayers(config.maxPlayers());

        register(hotbar);
        register(new VisitorListener(messages, hall, worlds, hotbar));
        // Falling is the visitor listener's: below an exhibit it leads back to the exhibit's arrival, not the hall.
        register(WorldProtection.during(() -> true, api.buildMode()).usable(WorldProtection::passage));

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            var commands = new CommandRegistry(event.registrar(), messages);
            commands.register(ArchiveSetup.create(pool, worlds, messages));
            commands.register(NoteCommand.create(messages, worlds, notes, config.noteMaxLength()));
        });

        worlds.start();
    }

    private void register(Listener listener) {
        getServer().getPluginManager().registerEvents(listener, this);
    }
}

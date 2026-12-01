package me.blockcraft.signs;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.command.CommandRegistry;
import me.blockcraft.common.message.Messages;
import me.blockcraft.signs.command.CreateSignCommand;
import me.blockcraft.signs.listener.SignBreakListener;
import me.blockcraft.signs.listener.SignClickListener;
import me.blockcraft.signs.sign.SignRenderer;
import me.blockcraft.signs.sign.SignStore;
import me.blockcraft.signs.sign.StatusSigns;
import org.bukkit.plugin.java.JavaPlugin;

public final class StatusSignsPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        var messages = Messages.load(getDataPath(), () -> getResource("messages.yml"), () -> getResource("messages.en.yml"), BlockcraftApi.get().tags());

        var signs = new StatusSigns(this,
                new SignStore(BlockcraftApi.get().map().file(this, "signs.yml"), getSLF4JLogger()),
                BlockcraftApi.get().groups(),
                new SignRenderer(messages));
        getSLF4JLogger().info("{} signs loaded", signs.load());
        signs.start();
        getServer().getPluginManager().registerEvents(signs, this);

        getServer().getPluginManager().registerEvents(new SignClickListener(this, signs), this);
        getServer().getPluginManager().registerEvents(new SignBreakListener(signs), this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                new CommandRegistry(event.registrar(), messages).register(CreateSignCommand.create(signs, messages)));
    }
}

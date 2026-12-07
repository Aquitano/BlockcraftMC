package me.blockcraft.api.coins;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Tasks;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

/** Credits a player off the main thread, through a short outage of the database, and acknowledges a successful write. */
public final class Coins {

    private Coins() {
    }

    public static void award(Plugin plugin, Player player, int amount) {
        award(plugin, player, amount, () -> { });
    }

    /** {@code onCredited} runs on the main thread once the coins are written and while the player is online. */
    public static void award(Plugin plugin, Player player, int amount, Runnable onCredited) {
        var uuid = player.getUniqueId();
        var name = BlockcraftApi.get().realName(player);
        var api = BlockcraftApi.get();
        var write = api.writes().retrying(() -> api.coins().add(uuid, name, amount));
        Tasks.async(plugin, () -> {
            write.run();
            return amount;
        }, credited -> {
            if (player.isOnline()) {
                api.notifications().rewardSound(player, Sounds.COINS);
                onCredited.run();
            }
        });
    }

    public static void award(Plugin plugin, UUID uuid, String name, int amount) {
        var api = BlockcraftApi.get();
        Tasks.async(plugin, api.writes().retrying(() -> api.coins().add(uuid, name, amount)));
    }
}

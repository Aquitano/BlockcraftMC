package me.blockcraft.api.menu;

import io.papermc.paper.event.player.PlayerClientLoadedWorldEvent;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.dialog.WelcomeDialog;
import me.blockcraft.api.pack.ResourcePacks;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.common.settings.PlayerSetting;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.Plugin;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

public final class FirstJoinWelcome implements Listener {

    private enum Step { LANGUAGE, CHOOSING, WELCOME, DONE }

    private static final class Arrival {
        private boolean loaded;
        private ProxyMessage.Welcome welcome;
        private LanguageMenu picker;
        private Step step = Step.LANGUAGE;
        private BooleanSupplier current;

        private Arrival(Player player) {
            current = BlockcraftApi.get().playerTasks().currentRequest(player);
        }
    }

    private final Map<Player, Arrival> arrivals = new IdentityHashMap<>();
    private final Plugin plugin;
    private final ResourcePacks packs;

    public FirstJoinWelcome(Plugin plugin, ResourcePacks packs) {
        this.plugin = plugin;
        this.packs = packs;
    }

    public void welcome(Player player, ProxyMessage.Welcome welcome) {
        var arrival = arrivals.computeIfAbsent(player, Arrival::new);
        if (arrival.welcome == null) {
            arrival.welcome = welcome;
            prompt(player, arrival);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        if (BlockcraftApi.get().isLobby()) arrivals.computeIfAbsent(event.getPlayer(), Arrival::new);
    }

    @EventHandler
    public void onLoaded(PlayerClientLoadedWorldEvent event) {
        var player = event.getPlayer();
        if (!BlockcraftApi.get().isLobby()) return;
        var arrival = arrivals.computeIfAbsent(player, Arrival::new);
        arrival.loaded = true;
        prompt(player, arrival);
    }

    @EventHandler
    public void onPack(PlayerResourcePackStatusEvent event) {
        var player = event.getPlayer();
        var arrival = arrivals.get(player);
        if (arrival != null) prompt(player, arrival);
    }

    private void prompt(Player player, Arrival arrival) {
        var current = arrival.current;
        if (arrival.welcome == null || !arrival.loaded || current == null || !current.getAsBoolean()
                || arrival.step == Step.CHOOSING || arrival.step == Step.DONE || !packs.applied(player)) return;
        Tasks.sync(plugin, () -> {
            if (arrivals.get(player) != arrival || arrival.current != current || !current.getAsBoolean()
                    || !packs.applied(player) || player.isDead()) return;
            var view = player.getOpenInventory();
            boolean pickerOpen = arrival.picker != null && view.getTopInventory().getHolder(false) == arrival.picker;
            if (!pickerOpen && view.getType() != InventoryType.CRAFTING && view.getType() != InventoryType.CREATIVE) return;
            if (arrival.step == Step.LANGUAGE) {
                var picker = LanguageMenu.firstJoin(player, viewer -> {
                    arrival.step = Step.WELCOME;
                    prompt(viewer, arrival);
                });
                var tasks = BlockcraftApi.get().playerTasks();
                tasks.invalidate(player);
                var choosing = tasks.currentRequest(player);
                if (picker.openNow(player)) {
                    arrival.picker = picker;
                    arrival.step = Step.CHOOSING;
                    arrival.current = choosing;
                } else {
                    arrival.current = null;
                }
            } else if (arrival.step == Step.WELCOME) {
                var welcome = arrival.welcome;
                var dialog = WelcomeDialog.create(player,
                        language -> GsonComponentSerializer.gson().deserialize(welcome.rulesJson(language)));
                arrival.step = Step.DONE;
                BlockcraftApi.get().playerTasks().invalidate(player);
                if (pickerOpen) player.closeInventory();
                player.showDialog(dialog);
                arrival.picker = null;
                BlockcraftApi.get().settings().clear(player, PlayerSetting.WELCOME);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        var arrival = arrivals.get(player);
        if (arrival == null || arrival.step == Step.DONE) return;
        var reason = event.getReason();
        arrival.current = switch (reason) {
            case PLAYER, PLUGIN, OPEN_NEW, CANT_USE -> BlockcraftApi.get().playerTasks().currentRequest(player);
            default -> null;
        };
        if (arrival.step == Step.CHOOSING && event.getInventory().getHolder(false) == arrival.picker) {
            var picker = arrival.picker;
            picker.afterPendingChoice(saved -> Tasks.sync(plugin, () -> {
                if (arrivals.get(player) != arrival || arrival.step != Step.CHOOSING || arrival.picker != picker
                        || player.getOpenInventory().getTopInventory().getHolder(false) == picker) return;
                arrival.step = reason == InventoryCloseEvent.Reason.PLAYER || saved ? Step.WELCOME : Step.LANGUAGE;
                arrival.picker = null;
                prompt(player, arrival);
            }));
        } else {
            prompt(player, arrival);
        }
    }

    @EventHandler
    public void onInput(PlayerInputEvent event) {
        var player = event.getPlayer();
        var arrival = arrivals.get(player);
        if (arrival == null || arrival.welcome == null || arrival.step == Step.DONE
                || (arrival.current != null && arrival.current.getAsBoolean())) return;
        // A dialog closes on the client. A new movement key is the next indication the player is back in the world.
        var keys = event.getInput();
        if (keys.isForward() || keys.isBackward() || keys.isLeft() || keys.isRight() || keys.isJump()) {
            arrival.current = BlockcraftApi.get().playerTasks().currentRequest(player);
            prompt(player, arrival);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        arrivals.remove(event.getPlayer());
    }
}

package me.blockcraft.system.ignore;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.proxy.Player;
import me.blockcraft.common.ignore.IgnoreRepository;
import me.blockcraft.common.ignore.IgnoreRepository.Ignored;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.system.LiveSession;
import me.blockcraft.system.network.ProxyChannel;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Whom each player ignores, by account, so a nick changes nothing. The list of an online player is read once at
 * login; every change is written here and told to the server the player is on, whose chat leaves the ignored
 * player out.
 */
public final class IgnoreList {

    private final IgnoreRepository repository;
    private final Map<UUID, Set<UUID>> ignored = new ConcurrentHashMap<>();

    public IgnoreList(IgnoreRepository repository) {
        this.repository = repository;
    }

    /** The accounts the login read as ignored by the player. */
    public void loaded(Player player, Set<UUID> accounts) {
        var stored = ConcurrentHashMap.<UUID>newKeySet();
        stored.addAll(accounts);
        ignored.put(player.getUniqueId(), stored);
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (LiveSession.endedBy(event)) {
            ignored.remove(event.getPlayer().getUniqueId());
        }
    }

    /** Both players are online, so the list read at login answers. */
    public boolean ignores(Player player, Player other) {
        return ignored.getOrDefault(player.getUniqueId(), Set.of()).contains(other.getUniqueId());
    }

    /** Reads the table for a player who is not online, so a friend request to an absent player is judged too. */
    public boolean ignores(UUID player, UUID other) {
        var cached = ignored.get(player);
        return cached == null ? repository.ignores(player, other) : cached.contains(other);
    }

    /** Skips the list read at login, so an account that must look offline answers as an offline one does. */
    public boolean storedIgnores(UUID player, UUID other) {
        return repository.ignores(player, other);
    }

    public List<Ignored> list(Player player) {
        return repository.list(player.getUniqueId());
    }

    /** False when the account was already ignored. */
    public boolean add(Player player, Ignored other) {
        if (!repository.add(player.getUniqueId(), other)) {
            return false;
        }
        ignored.computeIfPresent(player.getUniqueId(), (ignoredBy, accounts) -> {
            accounts.add(other.uuid());
            return accounts;
        });
        tell(player, other.uuid(), true);
        return true;
    }

    /** False when the account was not ignored. */
    public boolean remove(Player player, UUID other) {
        if (!repository.remove(player.getUniqueId(), other)) {
            return false;
        }
        ignored.computeIfPresent(player.getUniqueId(), (ignoredBy, accounts) -> {
            accounts.remove(other);
            return accounts;
        });
        tell(player, other, false);
        return true;
    }

    private static void tell(Player player, UUID other, boolean ignoring) {
        ProxyChannel.send(player, new ProxyMessage.Ignore(other, ignoring));
    }
}

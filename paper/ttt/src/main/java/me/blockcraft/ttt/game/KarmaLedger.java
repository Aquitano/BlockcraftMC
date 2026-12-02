package me.blockcraft.ttt.game;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Each player's karma on this server, and how much of it the shared table has yet to store. A save sends what changed
 * since the stored total, minus what earlier saves still underway carry. Once a save lands, the player counts from
 * the total the table holds now, which includes what another TTT server saved meanwhile; a failed save's change goes
 * out with the next one.
 */
final class KarmaLedger {

    private final Karma rules;
    private final Map<UUID, Integer> karma = new HashMap<>();
    /** Per loaded player, the stored total their karma counts from. */
    private final Map<UUID, Integer> base = new HashMap<>();
    /** Per loaded player, the change sent and not yet stored or failed. */
    private final Map<UUID, Integer> sending = new HashMap<>();

    KarmaLedger(Karma rules) {
        this.rules = rules;
    }

    int of(UUID player) {
        return karma.getOrDefault(player, rules.start());
    }

    void set(UUID player, int value) {
        karma.put(player, value);
    }

    boolean isLoaded(UUID player) {
        return base.containsKey(player);
    }

    /** Karma earned before the load counted from the start value, and keeps counting from it. */
    void load(UUID player, int stored) {
        base.putIfAbsent(player, karma.containsKey(player) ? rules.start() : stored);
        karma.putIfAbsent(player, stored);
    }

    void forget(UUID player) {
        karma.remove(player);
        base.remove(player);
        sending.remove(player);
    }

    void retain(Set<UUID> players) {
        karma.keySet().retainAll(players);
        base.keySet().retainAll(players);
        sending.keySet().retainAll(players);
    }

    /** The change of each loaded player among {@code players} that no save carries yet, now counted as sending. */
    Map<UUID, Integer> send(Collection<UUID> players) {
        var changes = new HashMap<UUID, Integer>();
        players.stream().filter(this::isLoaded).forEach(player -> {
            int change = of(player) - base.get(player) - sending.getOrDefault(player, 0);
            changes.put(player, change);
            sending.merge(player, change, Integer::sum);
        });
        return changes;
    }

    void stored(Map<UUID, Integer> sent, Map<UUID, Integer> totals) {
        sent.forEach((player, change) -> {
            var total = totals.get(player);
            if (settle(player, change) && total != null) {
                int unsaved = of(player) - base.get(player) - change;
                base.put(player, total);
                karma.put(player, Math.clamp(total + unsaved, 0, rules.max()));
            }
        });
    }

    void failed(Map<UUID, Integer> sent) {
        sent.forEach(this::settle);
    }

    /** False for a player who left, or was loaded anew, while the save was underway. */
    private boolean settle(UUID player, int change) {
        return sending.computeIfPresent(player, (ignored, underway) -> underway - change) != null;
    }
}

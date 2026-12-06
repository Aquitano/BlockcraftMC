package me.blockcraft.api.game;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Which players put out of the round still need a title that says so. A death whose title named the killer counts
 * until the respawn, so a game that puts the player out only then, as BedWars does when the bed falls in between,
 * shows one title for one death.
 */
final class OutTitles {

    private final Set<UUID> killerNamed = new HashSet<>();
    private final Set<UUID> untitled = new HashSet<>();

    void killerNamed(UUID player) {
        killerNamed.add(player);
    }

    void eliminated(UUID player) {
        if (!killerNamed.remove(player)) {
            untitled.add(player);
        }
    }

    void respawned(UUID player) {
        killerNamed.remove(player);
    }

    void revived(UUID player) {
        untitled.remove(player);
    }

    boolean takeUntitled(UUID player) {
        return untitled.remove(player);
    }
}

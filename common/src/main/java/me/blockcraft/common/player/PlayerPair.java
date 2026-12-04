package me.blockcraft.common.player;

import java.util.UUID;

/**
 * Two players as a table keyed by both stores them: ordered, so a pair has one row whoever is named first. The order is
 * that of their text, as the rows copied from MariaDB were written.
 */
public record PlayerPair(UUID first, UUID second) {

    public static PlayerPair of(UUID one, UUID two) {
        return one.toString().compareTo(two.toString()) <= 0 ? new PlayerPair(one, two) : new PlayerPair(two, one);
    }
}

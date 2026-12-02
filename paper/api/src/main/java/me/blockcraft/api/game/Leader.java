package me.blockcraft.api.game;

import java.util.UUID;

/** A place on a stats table's board: whose it is, under the name it was won with. */
public record Leader(UUID player, String name, int value) {
}

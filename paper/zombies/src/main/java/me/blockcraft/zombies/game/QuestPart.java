package me.blockcraft.zombies.game;

import java.util.Locale;

/** The spare parts the freight lift down to Kammer 7 needs. */
public enum QuestPart {
    WINCH, BOARD, GEARBOX;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}

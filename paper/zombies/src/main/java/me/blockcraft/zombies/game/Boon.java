package me.blockcraft.zombies.game;

import java.util.Locale;

/** A lasting upgrade a fighter picks between waves; {@code boons.values} in config.yml says what each one's value does. */
public enum Boon {
    MARKSMAN, HEADHUNTER, RAPID_FIRE, SCAVENGER, TOUGH, SECOND_WIND, GREEDY, BLADE;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}

package me.blockcraft.client.protocol;

import java.util.Locale;

/** Whether a held trigger keeps pulling, or every shot takes its own click. */
public enum FireMode {
    AUTOMATIC, SINGLE;

    public static FireMode of(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "automatic" -> AUTOMATIC;
            case "single" -> SINGLE;
            default -> throw new IllegalArgumentException("Unknown fire mode " + name + ", expected automatic or single");
        };
    }
}

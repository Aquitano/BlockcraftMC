package me.blockcraft.zombies.game.boss;

import java.util.Optional;
import java.util.regex.Pattern;

/** A number of ticks rolled anew each time from {@code min} to {@code max}, written {@code 20} or {@code 20to40} in config.yml. */
public record Span(int min, int max) {

    public static final Span ZERO = new Span(0, 0);
    private static final Pattern TEXT = Pattern.compile("(\\d+)(?:to(\\d+))?");

    public Span {
        if (min < 0 || max < min) {
            throw new IllegalArgumentException("A span runs from 0 or more up to at least its start: " + min + " to " + max);
        }
    }

    public static Optional<Span> parse(String text) {
        var match = TEXT.matcher(text.strip());
        if (!match.matches()) {
            return Optional.empty();
        }
        int min = Integer.parseInt(match.group(1));
        int max = match.group(2) == null ? min : Integer.parseInt(match.group(2));
        return max < min ? Optional.empty() : Optional.of(new Span(min, max));
    }

    /** {@code roll} is a random number in [0, 1). */
    public int roll(double roll) {
        return Math.min(max, min + (int) Math.floor(roll * (max - min + 1)));
    }

    public boolean varies() {
        return max > min;
    }

    /** Both ends times {@code factor}, each at least one tick. */
    public Span times(double factor) {
        int low = Math.max(1, (int) Math.round(min * factor));
        return new Span(low, Math.max(low, (int) Math.round(max * factor)));
    }

    @Override
    public String toString() {
        return varies() ? min + "to" + max : String.valueOf(min);
    }
}

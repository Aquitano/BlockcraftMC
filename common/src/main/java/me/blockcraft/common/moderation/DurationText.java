package me.blockcraft.common.moderation;

import me.blockcraft.common.message.Messages;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders a duration as its two largest non-zero units ("2 Tage 3 Stunden", "1 Stunde"), with the unit words taken
 * from {@code duration.*} in messages.yml. Seconds appear only below one minute.
 */
public final class DurationText {

    private record Unit(String key, long seconds) {
    }

    private static final long MINUTE = 60;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;

    private static final List<Unit> UNITS = List.of(
            new Unit("year", 365 * DAY),
            new Unit("month", 30 * DAY),
            new Unit("week", 7 * DAY),
            new Unit("day", DAY),
            new Unit("hour", HOUR),
            new Unit("minute", MINUTE));

    private static final int SHOWN_UNITS = 2;

    private final Messages messages;

    public DurationText(Messages messages) {
        this.messages = messages;
    }

    public String format(Duration duration) {
        long left = Math.max(0, duration.toSeconds());
        if (left < MINUTE) {
            return unit(left, "second");
        }
        var parts = new ArrayList<String>(SHOWN_UNITS);
        for (var unit : UNITS) {
            long amount = left / unit.seconds();
            if (amount > 0) {
                parts.add(unit(amount, unit.key()));
                if (parts.size() == SHOWN_UNITS) {
                    break;
                }
            }
            left %= unit.seconds();
        }
        return String.join(" ", parts);
    }

    private String unit(long amount, String key) {
        return amount + " " + messages.raw("duration." + key + (amount == 1 ? "" : "s"));
    }
}

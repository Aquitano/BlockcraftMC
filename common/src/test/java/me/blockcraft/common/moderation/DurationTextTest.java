package me.blockcraft.common.moderation;

import me.blockcraft.common.message.Messages;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.Assert.assertEquals;

public class DurationTextTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void showsTheTwoLargestNonZeroUnitsAndSecondsOnlyBelowAMinute() throws Exception {
        var units = """
                duration:
                  second: Sekunde
                  seconds: Sekunden
                  minute: Minute
                  minutes: Minuten
                  hour: Stunde
                  hours: Stunden
                  day: Tag
                  days: Tage
                  week: Woche
                  weeks: Wochen
                  month: Monat
                  months: Monate
                  year: Jahr
                  years: Jahre
                """;
        var text = new DurationText(Messages.load(folder.newFolder().toPath(),
                () -> new ByteArrayInputStream(units.getBytes(StandardCharsets.UTF_8))));

        assertEquals("0 Sekunden", text.format(Duration.ZERO));
        assertEquals("45 Sekunden", text.format(Duration.ofSeconds(45)));
        assertEquals("1 Minute", text.format(Duration.ofSeconds(119)));
        assertEquals("1 Stunde", text.format(Duration.ofHours(1)));
        assertEquals("2 Tage 3 Stunden", text.format(Duration.ofDays(2).plusHours(3).plusMinutes(59)));
        assertEquals("1 Jahr 5 Tage", text.format(Duration.ofDays(370).plusHours(4)));
        assertEquals("5 Jahre", text.format(Duration.ofDays(5 * 365)));
    }
}

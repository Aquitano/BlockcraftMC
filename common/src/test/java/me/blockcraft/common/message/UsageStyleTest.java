package me.blockcraft.common.message;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;

/**
 * A usage line in the proxy and in core opens with its section's prefix, either {@code <prefix>} or a section's own
 * {@code <colour>Name <arrow><reset>} as Party and Reports use, followed by {@code <error>Benutze /befehl} or
 * {@code <error>Usage: /command}. Required arguments sit in {@code \<…>}, optional ones in {@code […]}, and no further
 * tag follows.
 */
public class UsageStyleTest {

    private static final List<String> MODULES = List.of("velocity/system", "paper/core");
    private static final Map<String, String> VERBS = Map.of("messages.yml", "Benutze", "messages.en.yml", "Usage:");
    private static final String SECTION_PREFIX = "(?:<prefix>|<[\\w-]+>[^<]+ <arrow><reset>)";
    private static final Pattern USAGE_KEY = Pattern.compile("(?:^|[.-])(?:usage|use)(?:-[a-z-]+)?$");

    @Test
    public void everyUsageLineOpensWithItsSectionPrefixAndTheErrorColour() {
        var offending = new ArrayList<String>();
        for (String module : MODULES) {
            VERBS.forEach((file, verb) -> {
                var shape = Pattern.compile("^" + SECTION_PREFIX + "<error>" + verb + " /(?:[^<\\\\]|\\\\<)*$");
                MessageFiles.bundled(MessageFiles.ROOT.resolve(module), file).forEach((key, value) -> {
                    if (USAGE_KEY.matcher(key).find()) {
                        value.lines().filter(line -> !shape.matcher(line).matches())
                                .forEach(line -> offending.add(module + " " + file + " " + key + ": " + line));
                    }
                });
            });
        }
        assertEquals(String.join("\n", offending), List.of(), offending);
    }
}

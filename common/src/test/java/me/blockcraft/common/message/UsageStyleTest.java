package me.blockcraft.common.message;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;

/**
 * A usage line in the proxy and in core reads the same everywhere: the prefix, then {@code <error>Benutze /befehl} with
 * required arguments in {@code \<…>} and optional ones in {@code […]}, and no further colour.
 */
public class UsageStyleTest {

    private static final List<String> MODULES = List.of("velocity/system", "paper/core");
    private static final Map<String, String> VERBS = Map.of("messages.yml", "Benutze", "messages.en.yml", "Usage:");
    private static final Pattern USAGE_KEY = Pattern.compile("(?:^|[.-])(?:usage|use)(?:-[a-z-]+)?$");

    @Test
    public void everyUsageLineHasTheSameShape() {
        var offending = new ArrayList<String>();
        for (String module : MODULES) {
            VERBS.forEach((file, verb) -> {
                var shape = Pattern.compile("^(?:<prefix>|<[\\w-]+>[^<]+ <arrow><reset>)<error>" + verb + " /(?:[^<\\\\]|\\\\<)*$");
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

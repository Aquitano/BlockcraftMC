package me.blockcraft.common.message;

import me.blockcraft.common.config.YamlFile;
import org.junit.Test;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;

public class LocalizedCatalogTest {

    private static final Pattern TAG = Pattern.compile("(?<!\\\\)</?([a-z][a-z0-9_-]*)(?=[:>])");

    @Test
    public void translatedKeysExistAndKeepTheirMiniMessageTags() throws Exception {
        var problems = new ArrayList<String>();
        for (var module : MessageFiles.modules()) {
            var german = MessageFiles.bundled(module);
            var english = module.resolve("src/main/resources/messages.en.yml");
            if (german.isEmpty()) {
                continue;
            }
            if (Files.notExists(english)) {
                problems.add(module.getFileName() + " has no English catalog");
                continue;
            }
            try (var in = Files.newInputStream(english)) {
                var translated = YamlFile.flatten(YamlFile.load(in));
                german.keySet().stream().filter(key -> !translated.containsKey(key)).sorted().forEach(key ->
                        problems.add(module.getFileName() + "/" + key + " has no English entry"));
                translated.forEach((key, value) -> {
                    var original = german.get(key);
                    if (original == null) {
                        problems.add(module.getFileName() + "/" + key + " has no German entry");
                    } else if (!tags(original).equals(tags(value))) {
                        problems.add(module.getFileName() + "/" + key + " has different tags");
                    }
                });
            }
        }
        assertEquals(String.join("\n", problems), List.of(), problems);
    }

    private static Set<String> tags(String text) {
        return TAG.matcher(text).results().map(match -> match.group(1)).collect(Collectors.toSet());
    }
}

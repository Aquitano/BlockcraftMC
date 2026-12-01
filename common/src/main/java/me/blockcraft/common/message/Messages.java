package me.blockcraft.common.message;

import me.blockcraft.common.config.YamlFile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.io.InputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * MiniMessage strings loaded from a plugin's {@code messages.yml}, bundled defaults underneath;
 * {@code <prefix>} resolves to the {@code prefix} key everywhere, and the global resolvers a module
 * is loaded with (network.yml's addresses and palette) resolve in every message too.
 */
public final class Messages {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final Map<String, String> messages;
    private final TagResolver globals;

    private final Map<String, String> english;
    private final Messages prefixSource;
    private volatile Messages englishView;

    private Messages(Map<String, String> messages, Map<String, String> english, TagResolver globals, Messages prefixSource) {
        this.messages = messages;
        this.globals = globals;
        this.english = english;
        this.prefixSource = prefixSource;
    }

    public static Messages bundled(Supplier<InputStream> resource, TagResolver... globals) {
        try (var in = resource.get()) {
            return new Messages(YamlFile.flatten(YamlFile.load(in)), Map.of(), TagResolver.resolver(globals), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Messages load(Path dataDirectory, Supplier<InputStream> bundledDefault, TagResolver... globals) {
        return load(dataDirectory, bundledDefault, () -> null, globals);
    }

    public static Messages load(Path dataDirectory, Supplier<InputStream> bundledDefault, Supplier<InputStream> bundledEnglish,
                                TagResolver... globals) {
        var messages = YamlFile.flatten(YamlFile.loadWithDefaults(dataDirectory.resolve("messages.yml"), bundledDefault));
        try (var in = bundledEnglish.get()) {
            var english = in == null ? Map.<String, String>of() : YamlFile.flatten(YamlFile.load(in));
            return new Messages(messages, english, TagResolver.resolver(globals), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public boolean hasEnglish() {
        return !english.isEmpty() || prefixSource != null && prefixSource.hasEnglish();
    }

    public Messages forLanguage(Language language) {
        if (language == Language.GERMAN || !hasEnglish()) {
            return this;
        }
        var localized = englishView;
        if (localized == null) {
            var translated = new HashMap<>(messages);
            translated.putAll(english);
            localized = new Messages(translated, Map.of(), TagResolver.resolver(globals, language.paletteCondition()),
                    prefixSource == null ? null : prefixSource.forLanguage(language));
            englishView = localized;
        }
        return localized;
    }

    private TagResolver tags(TagResolver... resolvers) {
        return TagResolver.resolver(prefixOf(prefixSource == null ? messages : prefixSource.messages),
                globals, TagResolver.resolver(resolvers));
    }

    /** The same strings with more global resolvers; used to fold tags built from this very file back into it. */
    public Messages with(TagResolver... extra) {
        return new Messages(messages, english, TagResolver.resolver(globals, TagResolver.resolver(extra)), prefixSource);
    }

    /** The same strings under {@code other}'s {@code <prefix>}: shared texts said in the voice of the module that says them. */
    public Messages prefixedLike(Messages other) {
        return new Messages(messages, english, globals, other);
    }

    private static TagResolver prefixOf(Map<String, String> messages) {
        return Placeholder.parsed("prefix", messages.getOrDefault("prefix", ""));
    }

    public Component get(String key, TagResolver... resolvers) {
        return MINI.deserialize(raw(key), tags(resolvers));
    }

    public Component clientSelected(String key, String separator, TagResolver... resolvers) {
        var german = get(key, resolvers);
        var english = forLanguage(Language.ENGLISH).get(key, resolvers);
        return clientSelected(german, english, separator);
    }

    public List<Component> clientSelectedLines(String key, String separator, TagResolver... resolvers) {
        var german = getLines(key, resolvers);
        var english = forLanguage(Language.ENGLISH).getLines(key, resolvers);
        return java.util.stream.IntStream.range(0, Math.max(german.size(), english.size())).mapToObj(index ->
                clientSelected(index < german.size() ? german.get(index) : Component.empty(),
                        index < english.size() ? english.get(index) : Component.empty(), separator)).toList();
    }

    private static Component clientSelected(Component german, Component english, String separator) {
        if (german.equals(english)) return german;
        String fallback = german.equals(Component.empty()) ? "%2$s"
                : english.equals(Component.empty()) ? "%1$s" : "%1$s" + separator + "%2$s";
        return Component.translatable("blockcraft.selected_language")
                .fallback(fallback).arguments(german, english);
    }

    public Component bilingual(String key, Component separator, TagResolver... resolvers) {
        var german = get(key, resolvers);
        var english = forLanguage(Language.ENGLISH).get(key, resolvers);
        return german.equals(english) ? german : german.append(separator).append(english);
    }

    public Component pick(String key, TagResolver... resolvers) {
        String[] choices = raw(key).split("\n", -1);
        return MINI.deserialize(choices[ThreadLocalRandom.current().nextInt(choices.length)],
                tags(resolvers));
    }

    public Component pick(String key, int index, TagResolver... resolvers) {
        String[] choices = raw(key).split("\n", -1);
        return MINI.deserialize(choices[Math.floorMod(index, choices.length)], tags(resolvers));
    }

    /** Multi-line messages are written as a YAML list. */
    public List<Component> getLines(String key, TagResolver... resolvers) {
        TagResolver all = tags(resolvers);
        return Arrays.stream(raw(key).split("\n", -1)).map(line -> MINI.deserialize(line, all)).toList();
    }

    /** A multi-line message as one component, for screens, headers and tooltips. */
    public Component getJoined(String key, TagResolver... resolvers) {
        return Component.join(JoinConfiguration.newlines(), getLines(key, resolvers));
    }

    public boolean has(String key) {
        return messages.containsKey(key);
    }

    public String raw(String key) {
        return messages.getOrDefault(key, "<red><missing: " + key + ">");
    }
}

package me.blockcraft.common.message;

import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.util.Locale;
import java.util.Optional;

public enum Language {
    GERMAN("de"),
    ENGLISH("en");

    private final String key;
    private final Locale locale;

    Language(String key) {
        this.key = key;
        this.locale = Locale.forLanguageTag(key);
    }

    public String key() {
        return key;
    }

    public Locale locale() {
        return locale;
    }

    public TagResolver paletteCondition() {
        return Formatter.booleanChoice("if_english", this == ENGLISH);
    }

    public static Optional<Language> parse(String value) {
        return switch (value) {
            case "de" -> Optional.of(GERMAN);
            case "en" -> Optional.of(ENGLISH);
            case null, default -> Optional.empty();
        };
    }

    public static Language resolve(Optional<String> stored, Locale client) {
        return stored.flatMap(Language::parse).orElseGet(() ->
                client != null && client.getLanguage().equals("en") ? ENGLISH : GERMAN);
    }
}

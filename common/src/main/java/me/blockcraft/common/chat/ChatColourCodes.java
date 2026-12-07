package me.blockcraft.common.chat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/** How a line typed with {@code &} colour codes reaches its readers, for every chat that renders them and for {@link ChatFilter}. */
public final class ChatColourCodes {

    private static final LegacyComponentSerializer AMPERSAND = LegacyComponentSerializer.legacyAmpersand();

    private ChatColourCodes() {
    }

    public static Component render(String typed) {
        return AMPERSAND.deserialize(typed);
    }
}

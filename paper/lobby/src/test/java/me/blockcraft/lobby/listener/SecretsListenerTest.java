package me.blockcraft.lobby.listener;

import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.lobby.cosmetic.Secret;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.SignSide;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class SecretsListenerTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void onlyTheCompleteLegacySignDesignIsLocalized() throws Exception {
        var messages = Messages.load(folder.getRoot().toPath(),
                () -> getClass().getResourceAsStream("/messages.yml"),
                () -> getClass().getResourceAsStream("/messages.en.yml"));
        var listener = new SecretsListener(messages, messages, null);
        var secret = Arrays.stream(Secret.values()).filter(value -> value.trigger() == Secret.Trigger.SIGN).findFirst().orElseThrow();
        var border = messages.get("secrets.sign.border");
        var name = messages.get("secrets.sign.name", Placeholder.component("name", messages.get(secret.messageKey())));
        var lines = new ArrayList<>(List.of(border, messages.get("secrets.sign.tag"), name, border));

        var rendered = listener.render(sign(lines), Language.ENGLISH).orElseThrow();
        var english = messages.forLanguage(Language.ENGLISH);
        assertEquals(english.get("secrets.sign.name", Placeholder.component("name", english.get(secret.messageKey()))), rendered.get(2));
        assertEquals(name, lines.get(2));

        lines.set(3, Component.text("Operator's text"));
        assertTrue(listener.render(sign(lines), Language.ENGLISH).isEmpty());
    }

    private static Sign sign(List<Component> lines) {
        var side = SignSide.class.cast(Proxy.newProxyInstance(SignSide.class.getClassLoader(),
                new Class<?>[]{SignSide.class}, (proxy, method, args) -> lines.get((int) args[0])));
        return Sign.class.cast(Proxy.newProxyInstance(Sign.class.getClassLoader(),
                new Class<?>[]{Sign.class}, (proxy, method, args) -> side));
    }
}

package me.blockcraft.api.settings;

import me.blockcraft.common.message.Language;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class LocalizedBossBarTest {

    @Test
    public void twoViewersInOneRoundSeeTheirLanguageAcrossPhaseUpdates() {
        var german = new ArrayList<BossBar>();
        var english = new ArrayList<BossBar>();
        var first = viewer(german);
        var second = viewer(english);
        var bar = new LocalizedBossBar(BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);

        bar.update(1f, language -> Component.text(language == Language.GERMAN ? "Warten" : "Waiting"));
        bar.show(first, Language.GERMAN);
        bar.show(second, Language.ENGLISH);
        assertEquals(Component.text("Warten"), german.getFirst().name());
        assertEquals(Component.text("Waiting"), english.getFirst().name());

        bar.update(0.5f, language -> Component.text(language == Language.GERMAN ? "Rundenstart" : "Round starts"));
        assertEquals(Component.text("Rundenstart"), german.getFirst().name());
        assertEquals(Component.text("Round starts"), english.getFirst().name());
        assertEquals(0.5f, english.getFirst().progress(), 0f);

        bar.show(first, Language.ENGLISH);
        assertEquals(english, german);
        bar.hide(first);
        assertEquals(List.of(), german);
        assertEquals(1, english.size());
    }

    private static Player viewer(List<BossBar> visible) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    var bar = (BossBar) args[0];
                    switch (method.getName()) {
                        case "showBossBar" -> visible.add(bar);
                        case "hideBossBar" -> visible.remove(bar);
                        default -> throw new AssertionError(method.getName());
                    }
                    return null;
                });
    }
}

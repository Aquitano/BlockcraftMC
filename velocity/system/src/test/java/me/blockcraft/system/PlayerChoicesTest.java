package me.blockcraft.system;

import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.common.network.ProxyMessageCodec;
import me.blockcraft.common.settings.PlayerSetting;
import org.junit.Test;
import org.slf4j.LoggerFactory;

import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertThrows;

public class PlayerChoicesTest {

    @Test
    public void aFailedLanguageSaveDoesNotChangeTheCacheOrSendABackendUpdate() {
        var proxy = new FakeProxy();
        var player = proxy.join("Player");
        var backend = proxy.connect(player, "lobby");
        var choices = new PlayerChoices(null, LoggerFactory.getLogger(PlayerChoicesTest.class));
        choices.set(player, PlayerSetting.LANGUAGE, "de");

        assertThrows(RuntimeException.class, () -> choices.save(player, PlayerSetting.LANGUAGE, "en"));

        assertEquals(Language.GERMAN, choices.language(player));
        assertTrue(proxy.sentTo(backend).isEmpty());
    }

    @Test
    public void thePingLookupUsesTheStoredGreetingUntilLiveChoicesAreAvailable() {
        var player = new FakeProxy().join("Player");
        var choices = new PlayerChoices(null, LoggerFactory.getLogger(PlayerChoicesTest.class));
        var greeting = PlayerSetting.SERVER_LIST_GREETING;
        var optedIn = Optional.of(PlayerSetting.ON);

        assertFalse(choices.enabled(player.getUniqueId(), greeting, Optional.empty()));
        assertTrue(choices.enabled(player.getUniqueId(), greeting, optedIn));

        choices.set(player, greeting, PlayerSetting.OFF);
        assertFalse(choices.enabled(player.getUniqueId(), greeting, optedIn));
    }

    @Test
    public void kitChoicesReachTheNextBackendBeforeItsDatabaseReadCompletes() {
        var proxy = new FakeProxy();
        var choices = new PlayerChoices(null, LoggerFactory.getLogger(PlayerChoicesTest.class));
        var player = proxy.join("Player");
        var previous = proxy.connect(player, "skywars-1");
        choices.set(player, PlayerSetting.SKYWARS_KIT, "skywars.kit.archer");
        var current = proxy.connect(player, "skywars-2");
        choices.onServerConnected(new ServerPostConnectEvent(player, previous.getServer()));
        assertEquals(new ProxyMessage.Setting(PlayerSetting.SKYWARS_KIT, "skywars.kit.archer"),
                ProxyMessageCodec.decode(proxy.sentTo(current).getFirst(), ProxyMessage.ToBackend.class).orElseThrow());
    }

    @Test
    public void aSharedWeaponChoiceFollowsThePlayerToTheirNewBackend() {
        var proxy = new FakeProxy();
        var choices = new PlayerChoices(null, LoggerFactory.getLogger(PlayerChoicesTest.class));
        var player = proxy.join("Player");
        var previous = proxy.connect(player, "bedwars");
        choices.set(player, PlayerSetting.WEAPON_STYLE, "bone");
        var current = proxy.connect(player, "knockbackffa");

        choices.onServerConnected(new ServerPostConnectEvent(player, previous.getServer()));

        assertTrue(proxy.sentTo(previous).isEmpty());
        assertEquals(1, proxy.sentTo(current).size());
        assertEquals(new ProxyMessage.Setting(PlayerSetting.WEAPON_STYLE, "bone"),
                ProxyMessageCodec.decode(proxy.sentTo(current).getFirst(), ProxyMessage.ToBackend.class).orElseThrow());
    }
}

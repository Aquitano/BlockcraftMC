package me.blockcraft.system.listener;

import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.DisconnectEvent.LoginStatus;
import com.velocitypowered.api.event.player.PlayerChannelRegisterEvent;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import me.blockcraft.client.protocol.Channels;
import me.blockcraft.system.FakeProxy;
import me.blockcraft.system.SystemConfig;
import org.junit.Test;
import org.slf4j.helpers.NOPLogger;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ClientModGateTest {

    @Test
    public void aRefusedSecondLoginKeepsTheLiveSessionsMod() {
        var gate = new ClientModGate(new SystemConfig.ClientMod(Set.of("sternenfront"), Optional.empty()), null, null, null,
                NOPLogger.NOP_LOGGER);
        var player = new FakeProxy().join("Modded");
        gate.onRegister(new PlayerChannelRegisterEvent(player, List.of(MinecraftChannelIdentifier.from(Channels.STATE))));

        gate.onDisconnect(new DisconnectEvent(player, LoginStatus.CONFLICTING_LOGIN));
        assertTrue(gate.admits(player, "sternenfront"));

        gate.onDisconnect(new DisconnectEvent(player, LoginStatus.SUCCESSFUL_LOGIN));
        assertFalse(gate.admits(player, "sternenfront"));
    }
}

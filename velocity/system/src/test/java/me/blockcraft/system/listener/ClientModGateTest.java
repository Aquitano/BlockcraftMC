package me.blockcraft.system.listener;

import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.DisconnectEvent.LoginStatus;
import com.velocitypowered.api.event.player.PlayerChannelRegisterEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import me.blockcraft.client.protocol.Channels;
import me.blockcraft.system.FakeProxy;
import me.blockcraft.system.SystemConfig;
import org.junit.Test;
import org.slf4j.helpers.NOPLogger;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ClientModGateTest {

    @Test
    public void aRefusedSecondLoginKeepsTheLiveSessionsMod() {
        var proxy = new FakeProxy();
        var gate = new ClientModGate(new SystemConfig.ClientMod(Set.of("sternenfront"), Optional.empty()), null, null, null,
                NOPLogger.NOP_LOGGER);
        var player = proxy.join("Modded");
        gate.onRegister(new PlayerChannelRegisterEvent(player, List.of(MinecraftChannelIdentifier.from(Channels.STATE))));
        var refused = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> player.getUniqueId();
                    case "equals" -> self == args[0];
                    case "hashCode" -> System.identityHashCode(self);
                    default -> throw new AssertionError(method.getName());
                });

        gate.onDisconnect(new DisconnectEvent(refused, LoginStatus.CONFLICTING_LOGIN));
        gate.onDisconnect(new DisconnectEvent(refused, LoginStatus.PRE_SERVER_JOIN));
        assertTrue(gate.admits(player, "sternenfront"));

        gate.onDisconnect(new DisconnectEvent(player, LoginStatus.SUCCESSFUL_LOGIN));
        assertFalse(gate.admits(player, "sternenfront"));
    }

    @Test
    public void aReplacementConnectionDoesNotInheritTheMod() {
        var proxy = new FakeProxy();
        var gate = new ClientModGate(new SystemConfig.ClientMod(Set.of("sternenfront"), Optional.empty()), null, null, null,
                NOPLogger.NOP_LOGGER);
        var modded = proxy.join("Modded");
        gate.onRegister(new PlayerChannelRegisterEvent(modded, List.of(MinecraftChannelIdentifier.from(Channels.STATE))));
        var replacement = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> modded.getUniqueId();
                    case "equals" -> self == args[0];
                    case "hashCode" -> System.identityHashCode(self);
                    default -> throw new AssertionError(method.getName());
                });

        assertFalse(gate.admits(replacement, "sternenfront"));
        gate.onDisconnect(new DisconnectEvent(replacement, LoginStatus.SUCCESSFUL_LOGIN));
        assertTrue(gate.admits(modded, "sternenfront"));
    }

    @Test
    public void aRegistrationDeliveredAfterItsConnectionClosedSetsNoFlag() {
        var proxy = new FakeProxy();
        var gate = new ClientModGate(new SystemConfig.ClientMod(Set.of("sternenfront"), Optional.empty()), null, null, null,
                NOPLogger.NOP_LOGGER);
        var current = proxy.join("Modded");
        gate.onRegister(new PlayerChannelRegisterEvent(current, List.of(MinecraftChannelIdentifier.from(Channels.STATE))));
        var closed = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> current.getUniqueId();
                    case "isActive" -> false;
                    case "equals" -> self == args[0];
                    case "hashCode" -> System.identityHashCode(self);
                    default -> throw new AssertionError(method.getName());
                });

        gate.onRegister(new PlayerChannelRegisterEvent(closed, List.of(MinecraftChannelIdentifier.from(Channels.STATE))));
        assertFalse(gate.admits(closed, "sternenfront"));
        assertTrue(gate.admits(current, "sternenfront"));
    }
}

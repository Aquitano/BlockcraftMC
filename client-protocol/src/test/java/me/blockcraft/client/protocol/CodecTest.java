package me.blockcraft.client.protocol;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CodecTest {

    private static final ToClient.Weapon CARBINE = new ToClient.Weapon(FireMode.AUTOMATIC, 4, 8, 1, 0, 0.012, 4.5, 90, false,
            new Handling.Factors(1.4, 0.5, 1.8, 0.5, 12, 5), 0.6f,new ToClient.Sight(0.92f, false),
            new ToClient.Report(List.of(new ToClient.Cue("blockcraft:sternenfront.blaster.carbine", 1)), 0.15f, false));

    @Test
    public void everyMessageSurvivesTheTripOverTheWire() {
        for (var message : List.<ToServer>of(new ToServer.Hello(), new ToServer.Aim(true), new ToServer.Trigger(false),
                new ToServer.Shot(41, true, -179.5f, 89.9f))) {
            assertEquals(Optional.of(message), Codec.decodeToServer(Codec.encode(message)));
        }
        for (var message : List.<ToClient>of(
                new ToClient.Arsenal(Map.of("me.blockcraft.sternenfront.game.Blaster.CARBINE", CARBINE),
                        new Heat.Rules(8, 3, 40, 0.2, 0.25), new ToClient.Look(1.8f, 1.6f, 1.22f, 0.35f, 1.1f, 0.9f, 3, 2, 3)),
                new ToClient.Life(-7L, 12, "blockcraft:sternenfront/bolt_kolonien", "blockcraft:sternenfront/fx/flash_kolonien", 0x3D8BFF),
                new ToClient.WeaponState(0.5f, 12, Optional.of(new Heat.Window(1, 3)), 40, List.of(38, 40), OptionalInt.of(3)),
                new ToClient.Stopped(41, 12.5f),
                new ToClient.Deflected(-1204.5, 71.25, 380.125, 0x3D8BFF, true),
                new ToClient.Impact(-1204.5, 71.25, 380.125, ToClient.Face.WEST, 0xFF3D3D),
                new ToClient.ForceLightning(812, new ToClient.Anchor.OnEntity(812, -0.3f, 1.2f, 0.4f),
                        List.of(new ToClient.Anchor.OnEntity(90, 0, 1.1f, 0), new ToClient.Anchor.At(-1204.5, 71.25, 380.125)),
                        10, -3L, 3),
                new ToClient.Beacon(-1204.5, 71.25, 380.125, 30, 0xFF2020, 12),
                new ToClient.Bolt(-17, 812, -1204.5, 71.25, 380.125, 0.6f, -0.8f, 0, 0.75f, -0.2f, 0.25f, 4.5f, 90, false,
                        "blockcraft:sternenfront/bolt_kolonien", 0x3D8BFF, "blockcraft:sternenfront/fx/flash_kolonien", 0.3f))) {
            assertEquals(Optional.of(message), Codec.decodeToClient(Codec.encode(message)));
        }
    }

    @Test
    public void malformedInputDecodesToNothing() {
        var shot = Codec.encode(new ToServer.Shot(1, false, 0, 0));
        assertEquals(Optional.empty(), Codec.decodeToServer(new byte[0]));
        assertEquals(Optional.empty(), Codec.decodeToServer(new byte[] {9}));
        assertEquals(Optional.empty(), Codec.decodeToServer(Arrays.copyOf(shot, shot.length - 1)));
        assertEquals(Optional.empty(), Codec.decodeToServer(Arrays.copyOf(shot, shot.length + 1)));
        assertEquals(Optional.empty(), Codec.decodeToServer(new byte[Codec.MAX_INPUT_BYTES + 1]));

        var state = Codec.encode(new ToClient.WeaponState(0, 0, Optional.empty(), 0, List.of(), OptionalInt.empty()));
        state[state.length - 2] = (byte) 200;
        assertEquals(Optional.empty(), Codec.decodeToClient(state));
        assertEquals(Optional.empty(), Codec.decodeToClient(new byte[] {0, 1, (byte) 0xFF, (byte) 0xFF}));
        assertTrue(Codec.decodeToClient(new byte[Codec.MAX_STATE_BYTES + 1]).isEmpty());
        assertEquals(Optional.empty(), Codec.decodeToClient(Codec.encode(new ToClient.Deflected(Double.NaN, 64, 0, 0, false))));
        assertEquals(Optional.empty(), Codec.decodeToClient(Codec.encode(new ToClient.Impact(0, 1e12, 0, ToClient.Face.UP, 0))));
        assertEquals(Optional.empty(), Codec.decodeToClient(Codec.encode(new ToClient.ForceLightning(1,
                new ToClient.Anchor.OnEntity(1, Float.NaN, 0, 0), List.of(), 10, 0, 3))));
        assertEquals(Optional.empty(), Codec.decodeToClient(Codec.encode(new ToClient.Bolt(0, 1, 0, 64, 0, 0, 0, 1, 0, 0, 0, 4, 90,
                false, "", 0, "", 0))));
        assertEquals(Optional.empty(), Codec.decodeToClient(Codec.encode(new ToClient.Bolt(-1, 1, 0, 64, 0, 0, 0, 1, 0, 0, 0, 0, 90,
                false, "", 0, "", 0))));
        assertEquals(Optional.empty(), Codec.decodeToClient(Codec.encode(new ToClient.Bolt(-1, 1, 0, 64, 0, 0, 0, 0, 0, 0, 0, 4, 90,
                false, "", 0, "", 0))));
    }
}

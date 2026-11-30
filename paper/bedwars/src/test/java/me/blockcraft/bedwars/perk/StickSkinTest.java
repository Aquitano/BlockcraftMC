package me.blockcraft.bedwars.perk;

import me.blockcraft.api.cosmetic.WeaponStyle;
import me.blockcraft.common.network.operation.NetworkRequest;
import me.blockcraft.common.network.operation.OperationCodec;
import org.junit.Test;

import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;

public class StickSkinTest {

    @Test
    public void theProxyAndBedWarsAcceptEverySharedStickSkin() throws Exception {
        var shared = Arrays.stream(WeaponStyle.values()).map(WeaponStyle::key).collect(Collectors.toSet());
        var bedWars = Arrays.stream(StickSkin.values()).map(StickSkin::key).collect(Collectors.toSet());
        assertEquals(shared, bedWars);
        for (var key : shared) {
            var request = new OperationCodec.Request(UUID.randomUUID(), new NetworkRequest.SetWeaponStyle(key));
            assertEquals(request, OperationCodec.request(OperationCodec.encode(request)));
            assertEquals(key, StickSkin.byKey(key).orElseThrow().key());
        }
    }
}

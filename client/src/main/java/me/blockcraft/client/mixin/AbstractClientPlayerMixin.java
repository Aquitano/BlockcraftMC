package me.blockcraft.client.mixin;

import me.blockcraft.client.BlockcraftClient;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The sights' slow walk would narrow the view a second time, so while they zoom the walk leaves the view alone. */
@Mixin(AbstractClientPlayer.class)
abstract class AbstractClientPlayerMixin {

    @Inject(method = "getFieldOfViewModifier(ZF)F", at = @At("RETURN"), cancellable = true)
    private void blockcraft$sightsOnly(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> callback) {
        if ((Object) this instanceof LocalPlayer && BlockcraftClient.combat().view().zoomed()) {
            callback.setReturnValue(1f);
        }
    }
}

package me.blockcraft.client.mixin;

import me.blockcraft.client.BlockcraftClient;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
abstract class CameraMixin {

    @Inject(method = "calculateFov(F)F", at = @At("RETURN"), cancellable = true)
    private void blockcraft$zoom(float partialTick, CallbackInfoReturnable<Float> callback) {
        var view = BlockcraftClient.combat().view();
        if (view.zoomed()) {
            callback.setReturnValue(view.fov(callback.getReturnValueF(), partialTick));
        }
    }
}

package me.blockcraft.client.mixin;

import me.blockcraft.client.BlockcraftClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Firing or aiming a blaster ends a sprint and keeps the player from starting another. */
@Mixin(LocalPlayer.class)
abstract class LocalPlayerMixin {

    @Inject(method = "canStartSprinting()Z", at = @At("RETURN"), cancellable = true)
    private void blockcraft$noSprintStart(CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValueZ() && BlockcraftClient.combat().holdsFire(Minecraft.getInstance())) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "shouldStopRunSprinting()Z", at = @At("RETURN"), cancellable = true)
    private void blockcraft$endSprint(CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValueZ() && BlockcraftClient.combat().holdsFire(Minecraft.getInstance())) {
            callback.setReturnValue(true);
        }
    }
}

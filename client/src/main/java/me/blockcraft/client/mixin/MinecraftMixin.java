package me.blockcraft.client.mixin;

import me.blockcraft.client.BlockcraftClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void blockcraft$pullTrigger(CallbackInfoReturnable<Boolean> callback) {
        if (BlockcraftClient.combat().attack((Minecraft) (Object) this)) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void blockcraft$holdTrigger(boolean attacking, CallbackInfo callback) {
        if (attacking && BlockcraftClient.combat().controls((Minecraft) (Object) this)) {
            callback.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void blockcraft$raiseSights(CallbackInfo callback) {
        if (BlockcraftClient.combat().use((Minecraft) (Object) this)) {
            callback.cancel();
        }
    }
}

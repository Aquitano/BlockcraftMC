package me.blockcraft.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import me.blockcraft.client.BlockcraftClient;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A shot kicks the gun in its hand back towards the eyes and its muzzle up. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonHandsAndItemsRendererMixin {

    @Unique
    private static final float KICK_BACK = 0.08f;
    @Unique
    private static final float KICK_DEGREES = 6;

    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;applyItemArmTransform(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/HumanoidArm;F)V"))
    private void blockcraft$kick(PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, float frameTime, float pitch,
                                 InteractionHand hand, float attack, ItemStack item, float height, PoseStack poseStack,
                                 SubmitNodeCollector collector, int light, CallbackInfo callback) {
        float kick = BlockcraftClient.combat().effects().kick(hand);
        if (kick > 0) {
            poseStack.translate(0, 0, KICK_BACK * kick);
            poseStack.rotateDegrees(Axis.XP, KICK_DEGREES * kick);
        }
    }
}

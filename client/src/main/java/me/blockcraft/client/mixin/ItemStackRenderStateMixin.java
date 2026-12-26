package me.blockcraft.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import me.blockcraft.client.BlockcraftClient;
import me.blockcraft.client.Glows;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A tagged item hands its posed model to the mod, which draws over it or, for a bolt, instead of it. */
@Mixin(ItemStackRenderState.class)
abstract class ItemStackRenderStateMixin implements Glows.Tagged {

    @Shadow
    private int activeLayerCount;
    @Shadow
    private ItemStackRenderState.LayerRenderState[] layers;
    @Unique
    private Glows.@Nullable Tag blockcraft$tag;

    @Override
    public Glows.Tag blockcraft$tag() {
        if (blockcraft$tag == null) {
            blockcraft$tag = new Glows.Tag();
        }
        return blockcraft$tag;
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void blockcraft$untag(CallbackInfo callback) {
        if (blockcraft$tag != null) {
            blockcraft$tag.clear();
        }
    }

    @Inject(method = "submit", at = @At("HEAD"), cancellable = true)
    private void blockcraft$glow(PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int outline,
                                 CallbackInfo callback) {
        if (blockcraft$tag == null || !blockcraft$tag.tagged() || activeLayerCount == 0) {
            return;
        }
        poseStack.pushPose();
        ((LayerRenderStateAccessor) layers[0]).blockcraft$applyTransform(poseStack.last());
        boolean replaced = BlockcraftClient.glows().submit(blockcraft$tag, poseStack, collector);
        poseStack.popPose();
        if (replaced) {
            callback.cancel();
        }
    }
}

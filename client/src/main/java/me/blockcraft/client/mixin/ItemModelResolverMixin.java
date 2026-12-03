package me.blockcraft.client.mixin;

import me.blockcraft.client.BlockcraftClient;
import me.blockcraft.client.Glows;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every item drawn in the world passes here with its holder, so the mod learns which of them carry its light. */
@Mixin(ItemModelResolver.class)
abstract class ItemModelResolverMixin {

    @Inject(method = "updateForTopItem", at = @At("TAIL"))
    private void blockcraft$tag(ItemStackRenderState output, ItemStack item, ItemDisplayContext context, Level level, ItemOwner owner,
                                int seed, CallbackInfo callback) {
        BlockcraftClient.glows().tag(((Glows.Tagged) output).blockcraft$tag(), item, context, owner);
    }
}

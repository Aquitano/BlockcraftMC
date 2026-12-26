package me.blockcraft.client;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The pack models the mod draws its own light on, by the key their item carries as its first custom_model_data string,
 * and where on the model, in the model's sixteenths, that light runs. The colour is the item's first custom_model_data
 * colour, which also tints the pack's blade.
 */
enum Glow {

    /** Along the bolt model's length, which a stretched bolt makes the long rifle's beam. */
    BOLT(8, 8, -2.5f, 8, 8, 18.5f, true),
    BLADE(8, 10.56f, 8, 8, 32, 8, true),
    BLADE_75(8, 10.56f, 8, 8, 26.92f, 8, true),
    BLADE_50(8, 10.56f, 8, 8, 21.84f, 8, true),
    BLADE_25(8, 10.56f, 8, 8, 16.76f, 8, true),
    /** The Darksaber's black blade, which shows by the glow around it and so has no white core. */
    DARK_BLADE(8, 9.96f, 8, 7.74f, 30.16f, 8, false);

    private static final String PACK = "blockcraft:sternenfront/";
    private static final Map<String, Glow> BY_KEY = Map.ofEntries(
            Map.entry(PACK + "bolt_kolonien", BOLT),
            Map.entry(PACK + "bolt_hegemonie", BOLT),
            Map.entry(PACK + "lightsaber_jedi", BLADE),
            Map.entry(PACK + "lightsaber_sith", BLADE),
            Map.entry(PACK + "lightsaber_jedi_75", BLADE_75),
            Map.entry(PACK + "lightsaber_sith_75", BLADE_75),
            Map.entry(PACK + "lightsaber_jedi_50", BLADE_50),
            Map.entry(PACK + "lightsaber_sith_50", BLADE_50),
            Map.entry(PACK + "lightsaber_jedi_25", BLADE_25),
            Map.entry(PACK + "lightsaber_sith_25", BLADE_25),
            Map.entry(PACK + "relic_blade", DARK_BLADE));
    /** Where an item is part of the world; in a menu, on the ground or on a head it stays the pack's. */
    private static final Set<ItemDisplayContext> SHOWN = EnumSet.of(ItemDisplayContext.NONE, ItemDisplayContext.FIXED,
            ItemDisplayContext.THIRD_PERSON_LEFT_HAND, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
            ItemDisplayContext.FIRST_PERSON_LEFT_HAND, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND);
    private static final float SIXTEENTHS = 16;

    final float fromX;
    final float fromY;
    final float fromZ;
    final float toX;
    final float toY;
    final float toZ;
    final boolean core;

    Glow(float fromX, float fromY, float fromZ, float toX, float toY, float toZ, boolean core) {
        this.fromX = fromX / SIXTEENTHS;
        this.fromY = fromY / SIXTEENTHS;
        this.fromZ = fromZ / SIXTEENTHS;
        this.toX = toX / SIXTEENTHS;
        this.toY = toY / SIXTEENTHS;
        this.toZ = toZ / SIXTEENTHS;
        this.core = core;
    }

    boolean blade() {
        return this != BOLT;
    }

    static @Nullable Glow of(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        var key = data == null ? null : data.getString(0);
        return key == null ? null : BY_KEY.get(key);
    }

    static @Nullable Glow of(ItemStack stack, ItemDisplayContext context) {
        return SHOWN.contains(context) ? of(stack) : null;
    }

    /** The item's tint, white when it carries none. */
    static int colour(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        var colour = data == null ? null : data.getColor(0);
        return colour == null ? 0xFFFFFF : colour & 0xFFFFFF;
    }
}

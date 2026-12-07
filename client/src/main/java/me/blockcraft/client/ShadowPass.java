package me.blockcraft.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BooleanSupplier;

/**
 * Whether Iris is drawing its shadow map right now. Light added onto the picture casts no shadow, so the mod draws
 * nothing there. Asked through Iris's public API when Iris is installed, so the mod needs no build dependency on it.
 */
final class ShadowPass {

    private static final BooleanSupplier NOW = find();

    private ShadowPass() {
    }

    static boolean now() {
        return NOW.getAsBoolean();
    }

    private static BooleanSupplier find() {
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var instance = api.getMethod("getInstance").invoke(null);
            MethodHandle shadows = MethodHandles.publicLookup()
                    .findVirtual(api, "isRenderingShadowPass", MethodType.methodType(boolean.class)).bindTo(instance);
            return () -> {
                try {
                    return (boolean) shadows.invokeExact();
                } catch (Throwable broken) {
                    return false;
                }
            };
        } catch (ReflectiveOperationException | LinkageError absent) {
            return () -> false;
        }
    }
}

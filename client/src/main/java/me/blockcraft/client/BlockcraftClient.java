package me.blockcraft.client;

import me.blockcraft.client.protocol.Codec;
import me.blockcraft.client.protocol.ToServer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Registers the mod's channels and hooks. Each connection to a server starts a fresh {@link Combat}, which stays idle
 * until a Sternenfront server answers its hello with the arsenal.
 */
public final class BlockcraftClient implements ClientModInitializer {

    private static final Glows GLOWS = new Glows();
    private static Combat combat = fresh();

    /** The current connection's combat, for the mixins. */
    public static Combat combat() {
        return combat;
    }

    public static Glows glows() {
        return GLOWS;
    }

    @Override
    public void onInitializeClient() {
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Input.TYPE, Payloads.Input.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.State.TYPE, Payloads.State.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Payloads.State.TYPE,
                (payload, context) -> Codec.decodeToClient(payload.bytes()).ifPresent(combat::receive));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> restart());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> restart());
        ClientTickEvents.START_CLIENT_TICK.register(client -> combat.startTick(client));
        ClientTickEvents.END_CLIENT_TICK.register(client -> combat.endTick(client));
        ClientTickEvents.END_CLIENT_TICK.register(GLOWS::tick);
        LevelRenderEvents.COLLECT_SUBMITS.register(GLOWS::collectSubmits);
        HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, Identifier.parse("blockcraft:scope"),
                (graphics, delta) -> combat.view().drawReticle(graphics));
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, outline) -> !combat.controls(Minecraft.getInstance()));
    }

    private static void restart() {
        combat.logLife();
        combat.effects().clear();
        GLOWS.clear();
        combat = fresh();
    }

    private static Combat fresh() {
        return new Combat(BlockcraftClient::send, GLOWS);
    }

    private static void send(ToServer message) {
        if (ClientPlayNetworking.canSend(Payloads.Input.TYPE)) {
            ClientPlayNetworking.send(new Payloads.Input(Codec.encode(message)));
        }
    }
}

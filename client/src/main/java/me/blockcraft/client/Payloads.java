package me.blockcraft.client;

import me.blockcraft.client.protocol.Channels;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * The two channels as Minecraft payloads that carry the protocol's bytes untouched. Reading never fails here, so a
 * message the protocol cannot decode is dropped there instead of ending the connection.
 */
final class Payloads {

    private Payloads() {
    }

    record Input(byte[] bytes) implements CustomPacketPayload {

        static final Type<Input> TYPE = new Type<>(Identifier.parse(Channels.INPUT));
        static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC = StreamCodec.of(
                (buffer, payload) -> buffer.writeBytes(payload.bytes()), buffer -> new Input(rest(buffer)));

        @Override
        public Type<Input> type() {
            return TYPE;
        }
    }

    record State(byte[] bytes) implements CustomPacketPayload {

        static final Type<State> TYPE = new Type<>(Identifier.parse(Channels.STATE));
        static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (buffer, payload) -> buffer.writeBytes(payload.bytes()), buffer -> new State(rest(buffer)));

        @Override
        public Type<State> type() {
            return TYPE;
        }
    }

    private static byte[] rest(RegistryFriendlyByteBuf buffer) {
        byte[] bytes = new byte[buffer.readableBytes()];
        buffer.readBytes(bytes);
        return bytes;
    }
}

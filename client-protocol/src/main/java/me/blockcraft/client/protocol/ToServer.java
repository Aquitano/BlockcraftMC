package me.blockcraft.client.protocol;

/** What the client mod tells the server, on {@link Channels#INPUT}. */
public sealed interface ToServer {

    /** The mod is there and wants the arsenal. */
    record Hello() implements ToServer {
    }

    /** Right click went down or came up with a blaster in hand. */
    record Aim(boolean raised) implements ToServer {
    }

    /** Left click went down or came up with a blaster in hand; a fresh pull may catch a vent's window. */
    record Trigger(boolean down) implements ToServer {
    }

    /** One bolt the client fired, the next in this life's {@code sequence}, along the look it fired at. */
    record Shot(int sequence, boolean followUp, float yaw, float pitch) implements ToServer {
    }
}

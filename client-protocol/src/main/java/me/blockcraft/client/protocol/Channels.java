package me.blockcraft.client.protocol;

/**
 * The plugin channels between the client mod and the server. Each name carries the protocol's version, so a client
 * that registered them speaks this version, and the proxy's check for the channel checks the version too.
 */
public final class Channels {

    public static final String INPUT = "blockcraft:v1/input";
    public static final String STATE = "blockcraft:v1/state";

    private Channels() {
    }
}

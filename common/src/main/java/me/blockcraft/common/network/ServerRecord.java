package me.blockcraft.common.network;

/**
 * One live row of {@code bc_servers}: what the backend reported in its heartbeat, and how many players the proxy last
 * counted there, those it is still sending included. Either count can be seconds behind the other. A {@code quiet}
 * server has had no players for a while and stopped its heartbeat, so its row stays live however old it is.
 */
public record ServerRecord(ServerIdentity identity, ServerStatus status, int occupancy, boolean quiet) {

    public ServerRecord(ServerIdentity identity, ServerStatus status, int occupancy) {
        this(identity, status, occupancy, false);
    }

    public String name() {
        return identity.name();
    }

    public String group() {
        return identity.group();
    }

    public int online() {
        return Math.max(status.online(), occupancy);
    }

    public boolean joinable() {
        return status.state().acceptsPlayers() && online() < status.maxPlayers();
    }
}

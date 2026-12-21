package dev.powertodiumx.network;

import dev.powertodiumx.utilities.Preconditions;

import java.net.SocketAddress;
import java.time.Instant;

public final class Session {
    private final ConnectionId id;
    private final SocketAddress remoteAddress;
    private ConnectionState state = ConnectionState.CONNECTING;
    private Instant connectedAt;
    private Instant closedAt;

    public Session(ConnectionId id, SocketAddress remoteAddress) {
        this.id = Preconditions.requireNonNull(id, "id");
        this.remoteAddress = Preconditions.requireNonNull(remoteAddress, "remoteAddress");
    }

    public synchronized boolean transitionTo(ConnectionState next) {
        Preconditions.requireNonNull(next, "next");
        if (!state.canTransitionTo(next)) {
            return false;
        }
        state = next;
        if (next == ConnectionState.CONNECTED && connectedAt == null) {
            connectedAt = Instant.now();
        }
        if (next == ConnectionState.DISCONNECTED && closedAt == null) {
            closedAt = Instant.now();
        }
        return true;
    }

    public synchronized void close() {
        if (state == ConnectionState.DISCONNECTED) {
            return;
        }
        if (state != ConnectionState.DISCONNECTING) {
            transitionTo(ConnectionState.DISCONNECTING);
        }
        transitionTo(ConnectionState.DISCONNECTED);
    }

    public ConnectionId getId() {
        return id;
    }

    public SocketAddress getRemoteAddress() {
        return remoteAddress;
    }

    public synchronized ConnectionState getState() {
        return state;
    }

    public synchronized Instant getConnectedAt() {
        return connectedAt;
    }

    public synchronized Instant getClosedAt() {
        return closedAt;
    }
}

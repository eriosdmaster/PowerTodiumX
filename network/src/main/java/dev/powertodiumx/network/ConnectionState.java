package dev.powertodiumx.network;

public enum ConnectionState {
    CONNECTING,
    CONNECTED,
    AUTHENTICATING,
    AUTHENTICATED,
    DISCONNECTING,
    DISCONNECTED;

    public boolean canTransitionTo(ConnectionState next) {
        return switch (this) {
            case CONNECTING -> next == CONNECTED || next == DISCONNECTING || next == DISCONNECTED;
            case CONNECTED -> next == AUTHENTICATING || next == DISCONNECTING || next == DISCONNECTED;
            case AUTHENTICATING -> next == AUTHENTICATED || next == DISCONNECTING || next == DISCONNECTED;
            case AUTHENTICATED -> next == DISCONNECTING || next == DISCONNECTED;
            case DISCONNECTING -> next == DISCONNECTED;
            case DISCONNECTED -> false;
        };
    }
}

package dev.powertodiumx.network.session;

public enum ClientSessionState {
    AWAITING_NETWORK_SETTINGS,
    AWAITING_LOGIN,
    AWAITING_RESOURCE_PACKS,
    AWAITING_SPAWN,
    SPAWNED,
    CLOSED
}

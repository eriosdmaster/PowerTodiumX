package dev.powertodiumx.network;

import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.SocketAddress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionTest {
    @Test
    void followsValidTransitionsAndCloses() {
        Session session = new Session(ConnectionId.random(), address());

        assertEquals(ConnectionState.CONNECTING, session.getState());
        assertTrue(session.transitionTo(ConnectionState.CONNECTED));
        assertNotNull(session.getConnectedAt());
        assertFalse(session.transitionTo(ConnectionState.CONNECTING));

        session.close();

        assertEquals(ConnectionState.DISCONNECTED, session.getState());
        assertNotNull(session.getClosedAt());
    }

    @Test
    void rejectsInvalidTransition() {
        Session session = new Session(ConnectionId.random(), address());

        assertFalse(session.transitionTo(ConnectionState.AUTHENTICATED));
        assertEquals(ConnectionState.CONNECTING, session.getState());
    }

    private static SocketAddress address() {
        return InetSocketAddress.createUnresolved("localhost", 19132);
    }
}

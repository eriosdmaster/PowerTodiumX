package dev.powertodiumx.network;

import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.SocketAddress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionManagerTest {
    @Test
    void opensFindsAndRemovesSessions() {
        SessionManager manager = new SessionManager();
        Session session = manager.open(address());

        assertEquals(1, manager.size());
        assertTrue(manager.find(session.getId()).isPresent());
        assertTrue(manager.remove(session.getId()));
        assertEquals(ConnectionState.DISCONNECTED, session.getState());
        assertEquals(0, manager.size());
    }

    @Test
    void closeAllDisconnectsSessions() {
        SessionManager manager = new SessionManager();
        Session first = manager.open(address());
        Session second = manager.open(address());

        manager.closeAll();

        assertEquals(ConnectionState.DISCONNECTED, first.getState());
        assertEquals(ConnectionState.DISCONNECTED, second.getState());
        assertEquals(0, manager.size());
    }

    @Test
    void rejectsDuplicateRegistration() {
        SessionManager manager = new SessionManager();
        Session session = new Session(ConnectionId.random(), address());
        manager.register(session);

        assertThrows(IllegalArgumentException.class, () -> manager.register(session));
    }

    private static SocketAddress address() {
        return InetSocketAddress.createUnresolved("localhost", 19132);
    }
}

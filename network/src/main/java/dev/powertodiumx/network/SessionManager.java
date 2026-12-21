package dev.powertodiumx.network;

import dev.powertodiumx.utilities.Preconditions;

import java.net.SocketAddress;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class SessionManager {
    private final Map<ConnectionId, Session> sessions = new ConcurrentHashMap<>();

    public Session open(SocketAddress remoteAddress) {
        Session session = new Session(ConnectionId.random(), remoteAddress);
        register(session);
        return session;
    }

    public void register(Session session) {
        Preconditions.requireNonNull(session, "session");
        Session existing = sessions.putIfAbsent(session.getId(), session);
        if (existing != null) {
            throw new IllegalArgumentException("Session already registered: " + session.getId());
        }
    }

    public Optional<Session> find(ConnectionId id) {
        Preconditions.requireNonNull(id, "id");
        return Optional.ofNullable(sessions.get(id));
    }

    public boolean remove(ConnectionId id) {
        Preconditions.requireNonNull(id, "id");
        Session session = sessions.remove(id);
        if (session == null) {
            return false;
        }
        session.close();
        return true;
    }

    public List<Session> findByState(ConnectionState state) {
        Preconditions.requireNonNull(state, "state");
        return sessions.values().stream()
                .filter(session -> session.getState() == state)
                .toList();
    }

    public int size() {
        return sessions.size();
    }

    public void closeAll() {
        sessions.values().forEach(Session::close);
        sessions.clear();
    }
}

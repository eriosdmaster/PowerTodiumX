package dev.powertodiumx.network.session;

import dev.powertodiumx.bedrockprotocol.BedrockProtocol2259;
import dev.powertodiumx.network.Session;
import dev.powertodiumx.network.SessionManager;
import dev.powertodiumx.resourcepack.ResourcePackManager;
import dev.powertodiumx.utilities.Preconditions;
import org.cloudburstmc.protocol.bedrock.data.DisconnectFailReason;
import org.cloudburstmc.protocol.bedrock.data.PacketCompressionAlgorithm;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacketHandler;
import org.cloudburstmc.protocol.bedrock.packet.ClientCacheStatusPacket;
import org.cloudburstmc.protocol.bedrock.packet.DisconnectPacket;
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket;
import org.cloudburstmc.protocol.bedrock.packet.ModalFormResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.NetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.PlayStatusPacket;
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackChunkRequestPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePacksInfoPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackStackPacket;
import org.cloudburstmc.protocol.bedrock.packet.StartGamePacket;
import org.cloudburstmc.protocol.common.PacketSignal;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ClientSessionManager implements AutoCloseable {
    private final SessionManager networkSessions;
    private final LoginAuthenticator authenticator;
    private final ResourcePackManager resourcePacks;
    private final PlayerInitializer initializer;
    private final boolean onlineMode;
    private final int compressionThreshold;
    private final PacketCompressionAlgorithm compressionAlgorithm;
    private final Map<Session, ClientSession> sessions = new ConcurrentHashMap<>();
    private volatile dev.powertodiumx.network.nethernet.BedrockPacketHandler gameplayHandler;
    private volatile FormResponseHandler formResponseHandler;

    public ClientSessionManager(SessionManager networkSessions, LoginAuthenticator authenticator,
                                ResourcePackManager resourcePacks, PlayerInitializer initializer) {
        this(networkSessions, authenticator, resourcePacks, initializer, false, 0, PacketCompressionAlgorithm.NONE);
    }

    public ClientSessionManager(SessionManager networkSessions, LoginAuthenticator authenticator,
                                ResourcePackManager resourcePacks, PlayerInitializer initializer,
                                boolean onlineMode, int compressionThreshold,
                                PacketCompressionAlgorithm compressionAlgorithm) {
        this.networkSessions = Preconditions.requireNonNull(networkSessions, "networkSessions");
        this.authenticator = Preconditions.requireNonNull(authenticator, "authenticator");
        this.resourcePacks = resourcePacks;
        this.initializer = Preconditions.requireNonNull(initializer, "initializer");
        this.onlineMode = onlineMode;
        if (compressionThreshold < 0) {
            throw new IllegalArgumentException("compressionThreshold must not be negative");
        }
        this.compressionThreshold = compressionThreshold;
        this.compressionAlgorithm = Preconditions.requireNonNull(compressionAlgorithm, "compressionAlgorithm");
    }

    public void setGameplayHandler(dev.powertodiumx.network.nethernet.BedrockPacketHandler gameplayHandler) {
        this.gameplayHandler = gameplayHandler;
    }

    public void setFormResponseHandler(FormResponseHandler formResponseHandler) {
        this.formResponseHandler = formResponseHandler;
    }

    public Optional<ClientSession> findClientSession(UUID playerId) {
        Preconditions.requireNonNull(playerId, "playerId");
        return sessions.values().stream()
                .filter(client -> client.identity != null && client.identity.id().equals(playerId))
                .findFirst();
    }

    public ClientSession register(Session session, SessionPacketSender sender) {
        Preconditions.requireNonNull(session, "session");
        Preconditions.requireNonNull(sender, "sender");
        ClientSession client = new ClientSession(session, sender);
        ClientSession existing = sessions.putIfAbsent(session, client);
        if (existing != null) {
            throw new IllegalArgumentException("Client session is already registered: " + session.getId());
        }
        return client;
    }

    public BedrockPacketHandler handler(Session session) {
        Preconditions.requireNonNull(session, "session");
        if (!sessions.containsKey(session)) {
            throw new IllegalArgumentException("Unknown client session: " + session.getId());
        }
        return new BedrockPacketHandler() {
            @Override
            public PacketSignal handlePacket(BedrockPacket packet) {
                try {
                    ClientSessionManager.this.handle(session, packet);
                } catch (Exception exception) {
                    ClientSession client = sessions.get(session);
                    DisconnectFailReason reason = packet instanceof ResourcePackClientResponsePacket
                            || packet instanceof ResourcePackChunkRequestPacket
                            ? DisconnectFailReason.RESOURCE_PACK_PROBLEM : DisconnectFailReason.NOT_AUTHENTICATED;
                    if (client != null && client.state == ClientSessionState.SPAWNED) {
                        reason = DisconnectFailReason.UNKNOWN;
                    }
                    disconnect(client, reason, exception.getMessage() == null ? "Login failed" : exception.getMessage());
                }
                return PacketSignal.HANDLED;
            }

            @Override
            public void onDisconnect(CharSequence reason) {
                close(session);
            }
        };
    }

    public void handle(Session session, BedrockPacket packet) throws Exception {
        ClientSession client = sessions.get(session);
        if (client == null || client.state == ClientSessionState.CLOSED) {
            return;
        }
        synchronized (client) {
            if (packet instanceof RequestNetworkSettingsPacket request) {
                handleNetworkSettings(client, request);
            } else if (packet instanceof LoginPacket login) {
                handleLogin(client, login);
            } else if (packet instanceof ResourcePackClientResponsePacket response) {
                handleResourcePackResponse(client, response);
            } else if (packet instanceof ResourcePackChunkRequestPacket chunk) {
                handleChunkRequest(client, chunk);
            } else if (packet instanceof ClientCacheStatusPacket cache) {
                client.clientCacheEnabled = cache.isSupported();
            } else if (packet instanceof ModalFormResponsePacket formResponse
                    && client.state == ClientSessionState.SPAWNED) {
                FormResponseHandler handler = formResponseHandler;
                if (handler != null) {
                    handler.handle(client.session, formResponse.getFormId(), formResponse.getFormData());
                }
            } else if (client.state == ClientSessionState.SPAWNED && gameplayHandler != null) {
                gameplayHandler.handle(client.session, packet, true);
            }
        }
    }

    public boolean send(Session session, BedrockPacket packet) {
        ClientSession client = sessions.get(session);
        if (client == null) {
            return false;
        }
        client.sender.send(packet);
        return true;
    }

    public ClientSession get(Session session) {
        return sessions.get(session);
    }

    public void close(Session session) {
        ClientSession removed = sessions.remove(session);
        if (removed != null) {
            removed.state = ClientSessionState.CLOSED;
            closeResourcePacks(removed);
            networkSessions.remove(session.getId());
        }
    }

    @Override
    public void close() {
        for (ClientSession client : sessions.values()) {
            client.state = ClientSessionState.CLOSED;
            closeResourcePacks(client);
            client.sender.close();
        }
        sessions.clear();
        networkSessions.closeAll();
    }

    private void handleNetworkSettings(ClientSession client, RequestNetworkSettingsPacket request) {
        requireState(client, ClientSessionState.AWAITING_NETWORK_SETTINGS);
        if (request.getProtocolVersion() != BedrockProtocol2259.PROTOCOL_VERSION) {
            PlayStatusPacket status = new PlayStatusPacket();
            status.setStatus(request.getProtocolVersion() < BedrockProtocol2259.PROTOCOL_VERSION
                    ? PlayStatusPacket.Status.LOGIN_FAILED_CLIENT_OLD : PlayStatusPacket.Status.LOGIN_FAILED_SERVER_OLD);
            client.sender.send(status);
            disconnect(client, request.getProtocolVersion() < BedrockProtocol2259.PROTOCOL_VERSION
                    ? DisconnectFailReason.OUTDATED_CLIENT : DisconnectFailReason.OUTDATED_SERVER,
                    "Unsupported Bedrock protocol");
            return;
        }
        NetworkSettingsPacket settings = new NetworkSettingsPacket();
        settings.setCompressionThreshold(compressionThreshold);
        settings.setCompressionAlgorithm(compressionAlgorithm);
        settings.setClientThrottleEnabled(false);
        settings.setClientThrottleThreshold(0);
        settings.setClientThrottleScalar(0.0f);
        client.sender.send(settings);
        client.sender.compression(compressionAlgorithm, compressionThreshold);
        client.state = ClientSessionState.AWAITING_LOGIN;
    }

    private void handleLogin(ClientSession client, LoginPacket packet) throws Exception {
        requireState(client, ClientSessionState.AWAITING_LOGIN);
        ClientIdentity identity = authenticator.authenticate(packet);
        if (onlineMode && !identity.authenticated()) {
            throw new SecurityException("Online-mode login requires Mojang authentication");
        }
        if (!validName(identity.name())) {
            disconnect(client, DisconnectFailReason.INVALID_NAME, "Invalid player name");
            return;
        }
        client.sender.validateIdentity(identity.publicKey(), identity.xuid());
        client.identity = identity;
        client.state = ClientSessionState.AWAITING_RESOURCE_PACKS;

        PlayStatusPacket status = new PlayStatusPacket();
        status.setStatus(PlayStatusPacket.Status.LOGIN_SUCCESS);
        client.sender.send(status);
        if (resourcePacks != null) {
            resourcePacks.start(identity.id().toString(), client.sender::send);
        } else {
            ResourcePacksInfoPacket info = new ResourcePacksInfoPacket();
            info.setForcedToAccept(false);
            info.setHasAddonPacks(false);
            info.setScriptingEnabled(false);
            info.setWorldTemplateId(new java.util.UUID(0, 0));
            info.setWorldTemplateVersion("");
            client.sender.send(info);
        }
    }

    private void handleResourcePackResponse(ClientSession client,
                                             ResourcePackClientResponsePacket response) throws Exception {
        requireState(client, ClientSessionState.AWAITING_RESOURCE_PACKS);
        if (client.identity == null) {
            throw new IllegalStateException("Login identity is missing");
        }
        if (resourcePacks != null) {
            resourcePacks.handleResponse(client.identity.id().toString(), response);
            ResourcePackManager.State state = resourcePacks.getState(client.identity.id().toString());
            if (state == ResourcePackManager.State.COMPLETED) {
                initializePlayer(client);
            } else if (state == ResourcePackManager.State.REFUSED) {
                disconnect(client, DisconnectFailReason.RESOURCE_PACK_PROBLEM, "Resource packs were refused");
            }
            return;
        }
        if (response.getStatus() == ResourcePackClientResponsePacket.Status.REFUSED) {
            disconnect(client, DisconnectFailReason.RESOURCE_PACK_PROBLEM, "Resource packs were refused");
            return;
        }
        if (response.getStatus() == ResourcePackClientResponsePacket.Status.SEND_PACKS) {
            ResourcePackStackPacket stack = new ResourcePackStackPacket();
            stack.setForcedToAccept(false);
            stack.setGameVersion(BedrockProtocol2259.MINECRAFT_VERSION);
            client.sender.send(stack);
            client.resourcePackState = ResourcePackState.STACK_SENT;
            return;
        }
        if (response.getStatus() == ResourcePackClientResponsePacket.Status.COMPLETED
                && client.resourcePackState == ResourcePackState.STACK_SENT) {
            initializePlayer(client);
            return;
        }
        disconnect(client, DisconnectFailReason.RESOURCE_PACK_PROBLEM, "Invalid resource pack response");
    }

    private void handleChunkRequest(ClientSession client, ResourcePackChunkRequestPacket chunk) throws Exception {
        requireState(client, ClientSessionState.AWAITING_RESOURCE_PACKS);
        if (resourcePacks == null || client.identity == null) {
            disconnect(client, DisconnectFailReason.RESOURCE_PACK_PROBLEM, "No resource pack is available");
            return;
        }
        resourcePacks.handleChunkRequest(client.identity.id().toString(), chunk);
    }

    private void initializePlayer(ClientSession client) throws Exception {
        requireState(client, ClientSessionState.AWAITING_RESOURCE_PACKS);
        client.state = ClientSessionState.AWAITING_SPAWN;
        List<BedrockPacket> packets = initializer.initialize(client.identity, client.session);
        if (packets == null || packets.stream().noneMatch(StartGamePacket.class::isInstance)) {
            throw new IllegalStateException("Player initializer must provide a StartGamePacket before spawn");
        }
        for (BedrockPacket packet : packets) {
            client.sender.send(packet);
        }
        PlayStatusPacket spawn = new PlayStatusPacket();
        spawn.setStatus(PlayStatusPacket.Status.PLAYER_SPAWN);
        client.sender.send(spawn);
        client.state = ClientSessionState.SPAWNED;
    }

    private static void requireState(ClientSession client, ClientSessionState expected) {
        if (client.state != expected) {
            throw new IllegalStateException("Expected client state " + expected + " but was " + client.state);
        }
    }

    private static boolean validName(String name) {
        if (name == null || name.length() < 3 || name.length() > 16
                || name.charAt(0) == ' ' || name.charAt(name.length() - 1) == ' '
                || name.equalsIgnoreCase("console") || name.equalsIgnoreCase("rcon")) {
            return false;
        }
        for (int index = 0; index < name.length(); index++) {
            char character = name.charAt(index);
            boolean letter = character >= 'A' && character <= 'Z' || character >= 'a' && character <= 'z';
            boolean digit = character >= '0' && character <= '9';
            if (!letter && !digit && character != '_' && character != ' ') {
                return false;
            }
        }
        return true;
    }

    private void disconnect(ClientSession client, DisconnectFailReason reason, String message) {
        if (client == null || client.state == ClientSessionState.CLOSED) {
            return;
        }
        client.state = ClientSessionState.CLOSED;
        sessions.remove(client.session);
        closeResourcePacks(client);
        DisconnectPacket packet = new DisconnectPacket();
        packet.setReason(reason);
        packet.setKickMessage(message == null ? "Login failed" : message);
        packet.setFilteredMessage("");
        try {
            client.sender.send(packet);
        } finally {
            try {
                client.sender.close();
            } finally {
                networkSessions.remove(client.session.getId());
            }
        }
    }

    private void closeResourcePacks(ClientSession client) {
        if (resourcePacks != null && client.identity != null) {
            resourcePacks.close(client.identity.id().toString());
        }
    }

    private enum ResourcePackState {
        INFO_SENT,
        STACK_SENT
    }

    public static final class ClientSession {
        private final Session session;
        private final SessionPacketSender sender;
        private volatile ClientSessionState state = ClientSessionState.AWAITING_NETWORK_SETTINGS;
        private volatile ClientIdentity identity;
        private volatile boolean clientCacheEnabled;
        private ResourcePackState resourcePackState = ResourcePackState.INFO_SENT;

        private ClientSession(Session session, SessionPacketSender sender) {
            this.session = session;
            this.sender = sender;
        }

        public Session session() {
            return session;
        }

        public ClientSessionState state() {
            return state;
        }

        public ClientIdentity identity() {
            return identity;
        }

        public boolean clientCacheEnabled() {
            return clientCacheEnabled;
        }
    }
}

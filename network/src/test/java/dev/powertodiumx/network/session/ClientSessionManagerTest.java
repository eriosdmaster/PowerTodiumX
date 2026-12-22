package dev.powertodiumx.network.session;

import dev.powertodiumx.bedrockprotocol.BedrockProtocol2259;
import dev.powertodiumx.network.ConnectionId;
import dev.powertodiumx.network.Session;
import dev.powertodiumx.network.SessionManager;
import org.cloudburstmc.protocol.bedrock.data.DisconnectFailReason;
import org.cloudburstmc.protocol.bedrock.data.PacketCompressionAlgorithm;
import org.cloudburstmc.protocol.bedrock.data.auth.AuthType;
import org.cloudburstmc.protocol.bedrock.data.auth.TokenPayload;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.DisconnectPacket;
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket;
import org.cloudburstmc.protocol.bedrock.packet.NetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.PlayStatusPacket;
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackStackPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePacksInfoPacket;
import org.cloudburstmc.protocol.bedrock.packet.StartGamePacket;
import org.cloudburstmc.protocol.bedrock.packet.TextPacket;
import org.jose4j.json.JsonUtil;
import org.jose4j.jws.JsonWebSignature;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientSessionManagerTest {
    @Test
    void completesNetworkSettingsLoginResourcePacksAndSpawn() throws Exception {
        Fixture fixture = new Fixture();
        try {
            fixture.manager.setGameplayHandler((session, packet, reliable) -> fixture.gameplay.add(packet));
            fixture.manager.handle(fixture.session, request(2259));
            assertEquals(ClientSessionState.AWAITING_LOGIN, fixture.manager.get(fixture.session).state());
            assertTrue(fixture.sender.sent.get(0) instanceof NetworkSettingsPacket);
            assertEquals(PacketCompressionAlgorithm.ZLIB, fixture.sender.algorithm);
            assertEquals(256, fixture.sender.threshold);

            fixture.manager.handle(fixture.session, fixture.login());
            assertEquals(ClientSessionState.AWAITING_RESOURCE_PACKS, fixture.manager.get(fixture.session).state());
            assertEquals("Alex", fixture.manager.get(fixture.session).identity().name());
            assertEquals(fixture.identity.getPublic(), fixture.sender.validatedKey);
            assertTrue(fixture.sender.sent.stream().anyMatch(packet -> packet instanceof PlayStatusPacket status
                    && status.getStatus() == PlayStatusPacket.Status.LOGIN_SUCCESS));
            assertTrue(fixture.sender.sent.stream().anyMatch(packet -> packet instanceof ResourcePacksInfoPacket));

            fixture.manager.handle(fixture.session, response(ResourcePackClientResponsePacket.Status.SEND_PACKS));
            assertTrue(fixture.sender.sent.stream().anyMatch(packet -> packet instanceof ResourcePackStackPacket));
            fixture.manager.handle(fixture.session, response(ResourcePackClientResponsePacket.Status.COMPLETED));

            assertEquals(ClientSessionState.SPAWNED, fixture.manager.get(fixture.session).state());
            assertTrue(fixture.sender.sent.stream().anyMatch(packet -> packet instanceof StartGamePacket));
            assertTrue(fixture.sender.sent.stream().anyMatch(packet -> packet instanceof PlayStatusPacket status
                    && status.getStatus() == PlayStatusPacket.Status.PLAYER_SPAWN));
            TextPacket gameplay = new TextPacket();
            fixture.manager.handle(fixture.session, gameplay);
            assertEquals(List.of(gameplay), fixture.gameplay);
        } finally {
            fixture.manager.close();
        }
    }

    @Test
    void rejectsWrongProtocolAndRemovesSession() throws Exception {
        Fixture fixture = new Fixture();
        try {
            fixture.manager.handle(fixture.session, request(1));

            DisconnectPacket disconnect = fixture.sender.sent.stream()
                    .filter(packet -> packet instanceof DisconnectPacket)
                    .map(packet -> (DisconnectPacket) packet)
                    .findFirst().orElseThrow();
            assertEquals(DisconnectFailReason.OUTDATED_CLIENT, disconnect.getReason());
            assertTrue(fixture.sender.closed);
            assertNull(fixture.manager.get(fixture.session));
            assertEquals(0, fixture.networkSessions.size());
        } finally {
            fixture.manager.close();
        }
    }

    @Test
    void rejectsInvalidNameWithoutAcceptingLogin() throws Exception {
        Fixture fixture = new Fixture("console");
        try {
            fixture.manager.handle(fixture.session, request(2259));
            fixture.manager.handler(fixture.session).handlePacket(fixture.login());

            DisconnectPacket disconnect = fixture.sender.sent.stream()
                    .filter(packet -> packet instanceof DisconnectPacket)
                    .map(packet -> (DisconnectPacket) packet)
                    .findFirst().orElseThrow();
            assertEquals(DisconnectFailReason.INVALID_NAME, disconnect.getReason());
            assertNull(fixture.manager.get(fixture.session));
            assertFalse(fixture.sender.sent.stream().anyMatch(packet -> packet instanceof ResourcePacksInfoPacket));
        } finally {
            fixture.manager.close();
        }
    }

    private static RequestNetworkSettingsPacket request(int protocol) {
        RequestNetworkSettingsPacket request = new RequestNetworkSettingsPacket();
        request.setProtocolVersion(protocol);
        return request;
    }

    private static ResourcePackClientResponsePacket response(ResourcePackClientResponsePacket.Status status) {
        ResourcePackClientResponsePacket response = new ResourcePackClientResponsePacket();
        response.setStatus(status);
        return response;
    }

    private static final class Fixture {
        private final SessionManager networkSessions = new SessionManager();
        private final Session session = new Session(ConnectionId.random(), new InetSocketAddress("127.0.0.1", 19132));
        private final KeyPair identity;
        private final ClientIdentity clientIdentity;
        private final RecordingSender sender = new RecordingSender();
        private final List<BedrockPacket> gameplay = new ArrayList<>();
        private final ClientSessionManager manager;

        private Fixture() throws Exception {
            this("Alex");
        }

        private Fixture(String name) throws Exception {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp384r1"));
            identity = generator.generateKeyPair();
            clientIdentity = new ClientIdentity(UUID.randomUUID(), name, null, identity.getPublic(), false, Map.of());
            LoginAuthenticator authenticator = new LoginAuthenticator((token, type) -> clientIdentity, true);
            manager = new ClientSessionManager(networkSessions, authenticator, null,
                    (ignored, ignoredSession) -> List.of(new StartGamePacket()),
                    false, 256, PacketCompressionAlgorithm.ZLIB);
            networkSessions.register(session);
            manager.register(session, sender);
        }

        private LoginPacket login() throws Exception {
            String publicKey = Base64.getEncoder().encodeToString(identity.getPublic().getEncoded());
            JsonWebSignature clientData = new JsonWebSignature();
            clientData.setAlgorithmHeaderValue("ES384");
            clientData.setHeader("x5u", publicKey);
            clientData.setPayload(JsonUtil.toJson(Map.of("GameVersion", "1.26.70")));
            clientData.setKey(identity.getPrivate());
            LoginPacket login = new LoginPacket();
            login.setProtocolVersion(BedrockProtocol2259.PROTOCOL_VERSION);
            login.setAuthPayload(new TokenPayload("offline-token", AuthType.SELF_SIGNED));
            login.setClientJwt(clientData.getCompactSerialization());
            return login;
        }
    }

    private static final class RecordingSender implements SessionPacketSender {
        private final List<BedrockPacket> sent = new ArrayList<>();
        private PacketCompressionAlgorithm algorithm;
        private int threshold = -1;
        private PublicKey validatedKey;
        private boolean closed;

        @Override
        public void send(BedrockPacket packet) {
            sent.add(packet);
        }

        @Override
        public void compression(PacketCompressionAlgorithm algorithm, int threshold) {
            this.algorithm = algorithm;
            this.threshold = threshold;
        }

        @Override
        public void validateIdentity(PublicKey publicKey, String xuid) {
            this.validatedKey = publicKey;
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}

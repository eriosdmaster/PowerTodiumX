package dev.powertodiumx.network.session;

import dev.powertodiumx.bedrockprotocol.BedrockProtocol2259;
import dev.powertodiumx.bedrockcodec.BedrockPacketFrame;
import dev.powertodiumx.forms.Form;
import dev.powertodiumx.forms.FormManager;
import dev.powertodiumx.forms.FormResponse;
import dev.powertodiumx.forms.FormSender;
import dev.powertodiumx.forms.ModalForm;
import dev.powertodiumx.forms.ModalFormResponse;
import dev.powertodiumx.forms.SimpleForm;
import dev.powertodiumx.forms.SimpleFormResponse;
import dev.powertodiumx.network.ConnectionId;
import dev.powertodiumx.network.Session;
import dev.powertodiumx.network.SessionManager;
import org.cloudburstmc.protocol.bedrock.data.PacketCompressionAlgorithm;
import org.cloudburstmc.protocol.bedrock.data.auth.AuthType;
import org.cloudburstmc.protocol.bedrock.data.auth.TokenPayload;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket;
import org.cloudburstmc.protocol.bedrock.packet.ModalFormRequestPacket;
import org.cloudburstmc.protocol.bedrock.packet.ModalFormResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.StartGamePacket;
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
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkFormBridgeTest {
    @Test
    void sendsFormPacketsAndRoutesResponses() throws Exception {
        Fixture fixture = new Fixture();
        try {
            fixture.spawn();
            String formId = fixture.forms.send(fixture.bridge.sender(fixture.clientIdentity.id()),
                    new SimpleForm("Title", "Content", List.of("A", "B")));

            ModalFormRequestPacket request = fixture.sender.sent.stream()
                    .filter(packet -> packet instanceof ModalFormRequestPacket)
                    .map(packet -> (ModalFormRequestPacket) packet)
                    .reduce((first, second) -> second).orElseThrow();
            assertEquals(Integer.parseInt(formId), request.getFormId());
            assertTrue(request.getFormData().contains("\"type\":\"form\""));
            assertTrue(request.getFormData().contains("\"text\":\"B\""));

            fixture.manager.handle(fixture.session, formResponse(Integer.parseInt(formId), "1"));
            assertEquals(1, fixture.responses.size());
            assertEquals(new SimpleFormResponse(OptionalInt.of(1)), fixture.responses.get(0).response());
            assertEquals(0, fixture.forms.pendingCount());

            String cancelledId = fixture.forms.send(fixture.bridge.sender(fixture.clientIdentity.id()),
                    new ModalForm("Title", "Continue?", "Yes", "No"));
            fixture.manager.handle(fixture.session, formResponse(Integer.parseInt(cancelledId), null));
            assertEquals(new ModalFormResponse(ModalFormResponse.Decision.CLOSED),
                    fixture.responses.get(1).response());

            fixture.manager.handle(fixture.session, formResponse(999_999, "0"));
            assertEquals(2, fixture.responses.size());
        } finally {
            fixture.manager.close();
        }
    }

    @Test
    void formPacketsRoundTripThroughProtocol2259Codec() {
        BedrockProtocol2259 protocol = new BedrockProtocol2259();
        ModalFormRequestPacket request = new ModalFormRequestPacket();
        request.setFormId(7);
        request.setFormData("{\"type\":\"form\",\"title\":\"T\",\"content\":\"C\",\"buttons\":[{\"text\":\"A\"}]}");

        byte[] encoded = protocol.encode(request);
        try (BedrockPacketFrame frame = protocol.decode(encoded)) {
            ModalFormRequestPacket decoded = (ModalFormRequestPacket) frame.packet();
            assertEquals(7, decoded.getFormId());
            assertEquals(request.getFormData(), decoded.getFormData());
        }

        ModalFormResponsePacket response = new ModalFormResponsePacket();
        response.setFormId(7);
        response.setFormData("0");
        response.setCancelReason(java.util.Optional.empty());
        try (BedrockPacketFrame frame = protocol.decode(protocol.encode(response))) {
            ModalFormResponsePacket decoded = (ModalFormResponsePacket) frame.packet();
            assertEquals(7, decoded.getFormId());
            assertEquals("0", decoded.getFormData());
        }
    }

    @Test
    void rejectsUnknownPlayersAndNonNumericFormIds() throws Exception {
        Fixture fixture = new Fixture();
        try {
            fixture.spawn();
            assertThrows(IllegalArgumentException.class, () -> fixture.bridge.sender(UUID.randomUUID()));
            FormSender sender = fixture.bridge.sender(fixture.clientIdentity.id());
            assertEquals("Alex", sender.getName());
            assertThrows(IllegalArgumentException.class, () -> sender.sendForm("not-a-number",
                    new SimpleForm("Title", "Content", List.of("A"))));
        } finally {
            fixture.manager.close();
        }
    }

    private static ModalFormResponsePacket formResponse(int formId, String data) {
        ModalFormResponsePacket packet = new ModalFormResponsePacket();
        packet.setFormId(formId);
        packet.setFormData(data);
        return packet;
    }

    private record Submitted(FormSender sender, Form form, FormResponse response) {
    }

    private static final class Fixture {
        private final SessionManager networkSessions = new SessionManager();
        private final Session session = new Session(ConnectionId.random(), new InetSocketAddress("127.0.0.1", 19132));
        private final KeyPair identity;
        private final ClientIdentity clientIdentity;
        private final RecordingSender sender = new RecordingSender();
        private final List<Submitted> responses = new ArrayList<>();
        private final FormManager forms = new FormManager((formSender, form, response) ->
                responses.add(new Submitted(formSender, form, response)));
        private final ClientSessionManager manager;
        private final NetworkFormBridge bridge;

        private Fixture() throws Exception {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp384r1"));
            identity = generator.generateKeyPair();
            clientIdentity = new ClientIdentity(UUID.randomUUID(), "Alex", null, identity.getPublic(), false, Map.of());
            LoginAuthenticator authenticator = new LoginAuthenticator((token, type) -> clientIdentity, true);
            manager = new ClientSessionManager(networkSessions, authenticator, null,
                    (ignored, ignoredSession) -> List.of(new StartGamePacket()),
                    false, 256, PacketCompressionAlgorithm.ZLIB);
            bridge = new NetworkFormBridge(manager, forms);
            manager.setFormResponseHandler(bridge::handle);
            networkSessions.register(session);
            manager.register(session, sender);
        }

        private void spawn() throws Exception {
            RequestNetworkSettingsPacket request = new RequestNetworkSettingsPacket();
            request.setProtocolVersion(2259);
            manager.handle(session, request);
            manager.handle(session, login());
            ResourcePackClientResponsePacket sendPacks = new ResourcePackClientResponsePacket();
            sendPacks.setStatus(ResourcePackClientResponsePacket.Status.SEND_PACKS);
            manager.handle(session, sendPacks);
            ResourcePackClientResponsePacket completed = new ResourcePackClientResponsePacket();
            completed.setStatus(ResourcePackClientResponsePacket.Status.COMPLETED);
            manager.handle(session, completed);
            assertEquals(ClientSessionState.SPAWNED, manager.get(session).state());
        }

        private LoginPacket login() throws Exception {
            String publicKey = Base64.getEncoder().encodeToString(identity.getPublic().getEncoded());
            JsonWebSignature clientData = new JsonWebSignature();
            clientData.setAlgorithmHeaderValue("ES384");
            clientData.setHeader("x5u", publicKey);
            clientData.setPayload(JsonUtil.toJson(Map.of("GameVersion", "1.26.70")));
            clientData.setKey(identity.getPrivate());
            LoginPacket login = new LoginPacket();
            login.setProtocolVersion(2259);
            login.setAuthPayload(new TokenPayload("offline-token", AuthType.SELF_SIGNED));
            login.setClientJwt(clientData.getCompactSerialization());
            return login;
        }
    }

    private static final class RecordingSender implements SessionPacketSender {
        private final List<BedrockPacket> sent = new ArrayList<>();

        @Override
        public void send(BedrockPacket packet) {
            sent.add(packet);
        }

        @Override
        public void compression(PacketCompressionAlgorithm algorithm, int threshold) {
        }

        @Override
        public void validateIdentity(PublicKey publicKey, String xuid) {
        }
    }
}

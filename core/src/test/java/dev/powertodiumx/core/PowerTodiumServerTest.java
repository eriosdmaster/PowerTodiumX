package dev.powertodiumx.core;

import dev.powertodiumx.command.CommandSender;
import dev.powertodiumx.configuration.ServerSettings;
import dev.powertodiumx.events.EventPriority;
import dev.powertodiumx.forms.SimpleForm;
import dev.powertodiumx.forms.SimpleFormResponse;
import dev.powertodiumx.network.ConnectionState;
import dev.powertodiumx.network.Session;
import dev.powertodiumx.network.session.ClientIdentity;
import dev.powertodiumx.network.session.ClientSessionManager;
import dev.powertodiumx.network.session.ClientSessionState;
import dev.powertodiumx.network.session.LoginAuthenticator;
import dev.powertodiumx.network.session.SessionPacketSender;
import dev.powertodiumx.pluginapi.Plugin;
import dev.powertodiumx.pluginapi.PluginManager;
import dev.powertodiumx.pluginloader.PluginLoader;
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
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PowerTodiumServerTest {
    @Test
    void lifecyclePublishesEventsAndExposesWorkingCommands() {
        PowerTodiumServer server = new PowerTodiumServer();
        List<String> events = new ArrayList<>();
        server.getEventBus().register(ServerEvents.Starting.class, EventPriority.NORMAL, event -> events.add("starting"));
        server.getEventBus().register(ServerEvents.Started.class, EventPriority.NORMAL, event -> events.add("started"));
        server.getEventBus().register(ServerEvents.Stopping.class, EventPriority.NORMAL, event -> events.add("stopping"));
        server.getEventBus().register(ServerEvents.Stopped.class, EventPriority.NORMAL, event -> events.add("stopped"));

        server.start();
        assertTrue(server.isRunning());
        TestSender sender = new TestSender();
        assertTrue(server.getCommandDispatcher().dispatch(sender, "version"));
        assertEquals(List.of("PowerTodiumX 0.1.0-SNAPSHOT"), sender.messages);

        server.stop();

        assertEquals(ServerState.STOPPED, server.getState());
        assertEquals(List.of("starting", "started", "stopping", "stopped"), events);
        assertTrue(server.getScheduler().isClosed());
    }

    @Test
    void stopClosesNetworkSessions() {
        PowerTodiumServer server = new PowerTodiumServer();
        Session session = server.getSessionManager().open(InetSocketAddress.createUnresolved("localhost", 19132));
        server.start();

        server.stop();

        assertEquals(ConnectionState.DISCONNECTED, session.getState());
        assertEquals(0, server.getSessionManager().size());
    }

    @Test
    void exposesConfiguredSettings() {
        ServerSettings settings = new ServerSettings("127.0.0.1", 19133, 50, "Test Server");
        PowerTodiumServer server = new PowerTodiumServer(settings);

        assertEquals(settings, server.getSettings());
        server.stop();
    }

    @Test
    void rejectsSecondStart() {
        PowerTodiumServer server = new PowerTodiumServer();
        server.start();
        try {
            assertThrows(IllegalStateException.class, server::start);
        } finally {
            server.stop();
        }
    }

    @Test
    void stopIsIdempotent() {
        PowerTodiumServer server = new PowerTodiumServer();

        server.stop();
        server.stop();

        assertEquals(ServerState.STOPPED, server.getState());
    }

    @Test
    void optionalPluginLoaderParticipatesInServerLifecycle(@TempDir Path temp) throws Exception {
        Path pluginDirectory = Files.createDirectories(temp.resolve("test"));
        String mainClass = TestPlugin.class.getName();
        String classResource = mainClass.replace('.', '/') + ".class";
        try (InputStream input = TestPlugin.class.getClassLoader().getResourceAsStream(classResource);
             JarOutputStream jar = new JarOutputStream(Files.newOutputStream(pluginDirectory.resolve("test.jar")))) {
            jar.putNextEntry(new JarEntry(classResource));
            input.transferTo(jar);
            jar.closeEntry();
        }
        Files.writeString(pluginDirectory.resolve("plugin.json"), """
                {
                  "name": "test",
                  "version": "1.0.0",
                  "main": "%s",
                  "api": "1.0"
                }
                """.formatted(mainClass));
        TestPlugin.disables = 0;
        PluginManager plugins = new PluginManager();
        PowerTodiumServer server = new PowerTodiumServer();
        server.setPluginLoader(new PluginLoader(temp, plugins));
        server.start();
        assertEquals(Set.of("test"), plugins.getEnabledPlugins());

        server.stop();

        assertEquals(0, plugins.size());
        assertEquals(1, TestPlugin.disables);
    }

    @Test
    void composesDefaultWorldInitializerAndNetworkForms() throws Exception {
        PowerTodiumServer server = new PowerTodiumServer();
        List<ServerEvents.FormSubmitted> submitted = new ArrayList<>();
        server.getEventBus().register(ServerEvents.FormSubmitted.class, EventPriority.NORMAL, submitted::add);
        server.start();
        assertEquals(1, server.getWorldManager().size());
        assertTrue(server.getWorldManager().getActiveWorld().isPresent());

        UUID playerId = UUID.randomUUID();
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp384r1"));
        KeyPair identity = generator.generateKeyPair();
        ClientIdentity clientIdentity = new ClientIdentity(playerId, "Alex", null, identity.getPublic(), false, Map.of());
        LoginAuthenticator authenticator = new LoginAuthenticator((token, type) -> clientIdentity, true);
        ClientSessionManager sessions = server.createClientSessionManager(authenticator, null);
        RecordingSender sender = new RecordingSender();
        try {
            Session session = server.getSessionManager().open(new InetSocketAddress("127.0.0.1", 19132));
            sessions.register(session, sender);

            RequestNetworkSettingsPacket request = new RequestNetworkSettingsPacket();
            request.setProtocolVersion(2259);
            sessions.handle(session, request);
            sessions.handle(session, login(identity));
            ResourcePackClientResponsePacket sendPacks = new ResourcePackClientResponsePacket();
            sendPacks.setStatus(ResourcePackClientResponsePacket.Status.SEND_PACKS);
            sessions.handle(session, sendPacks);
            ResourcePackClientResponsePacket completed = new ResourcePackClientResponsePacket();
            completed.setStatus(ResourcePackClientResponsePacket.Status.COMPLETED);
            sessions.handle(session, completed);

            assertEquals(ClientSessionState.SPAWNED, sessions.get(session).state());
            StartGamePacket start = sender.sent.stream()
                    .filter(packet -> packet instanceof StartGamePacket)
                    .map(packet -> (StartGamePacket) packet)
                    .findFirst().orElseThrow();
            assertEquals("world", start.getLevelName());
            assertEquals(1, server.getPlayerRegistry().size());

            String formId = server.sendForm(playerId, new SimpleForm("Title", "Content", List.of("A", "B")));
            ModalFormRequestPacket formRequest = sender.sent.stream()
                    .filter(packet -> packet instanceof ModalFormRequestPacket)
                    .map(packet -> (ModalFormRequestPacket) packet)
                    .reduce((first, second) -> second).orElseThrow();
            assertEquals(Integer.parseInt(formId), formRequest.getFormId());
            assertTrue(formRequest.getFormData().contains("\"type\":\"form\""));

            ModalFormResponsePacket formResponse = new ModalFormResponsePacket();
            formResponse.setFormId(Integer.parseInt(formId));
            formResponse.setFormData("1");
            sessions.handle(session, formResponse);

            assertEquals(1, submitted.size());
            assertEquals("Alex", submitted.get(0).player());
            assertEquals(new SimpleFormResponse(OptionalInt.of(1)), submitted.get(0).response());
            assertEquals(0, server.getFormManager().pendingCount());
        } finally {
            sessions.close();
            server.stop();
        }
    }

    private static LoginPacket login(KeyPair identity) throws Exception {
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

    public static class TestPlugin implements Plugin {
        private static int disables;

        @Override
        public String getName() {
            return "test";
        }

        @Override
        public void onDisable() {
            disables++;
        }
    }

    private static final class TestSender implements CommandSender {
        private final List<String> messages = new ArrayList<>();

        @Override
        public String getName() {
            return "test";
        }

        @Override
        public boolean hasPermission(String permission) {
            return true;
        }

        @Override
        public void sendMessage(String message) {
            messages.add(message);
        }
    }
}

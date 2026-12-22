package dev.powertodiumx.network.nethernet;

import dev.powertodiumx.bedrockcodec.BedrockPacketCodec;
import dev.powertodiumx.network.SessionManager;
import dev.powertodiumx.network.session.ClientIdentity;
import dev.powertodiumx.network.session.ClientSessionManager;
import dev.powertodiumx.network.session.LoginAuthenticator;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.util.ReferenceCountUtil;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannelFactory;
import org.cloudburstmc.netty.channel.nethernet.NetherNetPacket;
import org.cloudburstmc.netty.channel.nethernet.config.NetherChannelOption;
import org.cloudburstmc.netty.channel.nethernet.signaling.HttpSignalingSettings;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetHTTPClientSignaling;
import org.cloudburstmc.netty.util.nethernet.OperatorIdentity;
import org.cloudburstmc.netty.util.nethernet.TokenTrust;
import org.cloudburstmc.protocol.bedrock.BedrockClientSession;
import org.cloudburstmc.protocol.bedrock.BedrockPeer;
import org.cloudburstmc.protocol.bedrock.PacketDirection;
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.cloudburstmc.protocol.bedrock.data.auth.AuthType;
import org.cloudburstmc.protocol.bedrock.data.auth.TokenPayload;
import org.cloudburstmc.protocol.bedrock.netty.codec.batch.BedrockBatchDecoder;
import org.cloudburstmc.protocol.bedrock.netty.codec.batch.BedrockBatchEncoder;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.CompressionCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.NoopCompression;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.SimpleCompressionStrategy;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec_v3;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacketHandler;
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket;
import org.cloudburstmc.protocol.bedrock.packet.NetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.PlayStatusPacket;
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackStackPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePacksInfoPacket;
import org.cloudburstmc.protocol.common.PacketSignal;
import org.jose4j.json.JsonUtil;
import org.jose4j.jws.JsonWebSignature;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetherNetClientSessionTest {
    @Test
    void completesLoginSessionOverNetherNetLoopback() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp384r1"));
        KeyPair playerKeys = generator.generateKeyPair();
        String playerXuid = "2535000000000001";
        OperatorIdentity clientOperator = new OperatorIdentity(playerKeys.getPrivate(), playerKeys.getPublic(),
                null, "client.test");
        OperatorIdentity clientIdentity = clientOperator.forPlayer(playerXuid, "LoopbackPlayer");
        OperatorIdentity serverIdentity = OperatorIdentity.generate("loopback.test");
        NetherNetSettings settings = new NetherNetSettings(
                new InetSocketAddress("127.0.0.1", port), serverIdentity,
                TokenTrust.pinnedTo(clientIdentity.publicKey()),
                new org.cloudburstmc.netty.channel.nethernet.signaling.PongData.Builder()
                        .setServerName("PowerTodiumX").setProtocol(2259).setVersion("1.26.70")
                        .setTransportLayer(2).build(), true, false);
        SessionManager sessions = new SessionManager();
        ClientIdentity authenticated = new ClientIdentity(UUID.randomUUID(), "LoopbackPlayer", playerXuid,
                playerKeys.getPublic(), true, Map.of());
        LoginAuthenticator authenticator = new LoginAuthenticator((token, type) -> authenticated, false);
        ClientSessionManager clientSessions = new ClientSessionManager(sessions, authenticator, null,
                (identity, session) -> List.of());
        CountDownLatch resourcePackStack = new CountDownLatch(1);
        CountDownLatch sessionReady = new CountDownLatch(1);
        AtomicReference<BedrockClientSession> clientSession = new AtomicReference<>();
        EventLoopGroup clientGroup = new NioEventLoopGroup(1);
        Channel client = null;
        try (NetherNetTransport transport = new NetherNetTransport(settings, sessions,
                new BedrockPacketCodec(Bedrock_v2259.CODEC), (session, packet, reliable) -> { }, clientSessions)) {
            transport.start();
            LoginPacket login = login(playerKeys, playerXuid);
            Bootstrap bootstrap = new Bootstrap()
                    .group(clientGroup)
                    .channelFactory(NetherNetChannelFactory.client(
                            new NetherNetHTTPClientSignaling(HttpSignalingSettings.DEFAULT)))
                    .option(NetherChannelOption.NETHER_CLIENT_HANDSHAKE_TIMEOUT_MS, 20_000)
                    .option(NetherChannelOption.NETHER_CLIENT_MAX_HANDSHAKE_ATTEMPTS, 1)
                    .option(NetherChannelOption.NETHER_CLIENT_IDENTITY, clientIdentity)
                    .option(NetherChannelOption.NETHER_CLIENT_SERVER_TRUST, TokenTrust.pinnedTo(serverIdentity.publicKey()))
                    .handler(new ClientPipeline(clientSession, login, resourcePackStack, sessionReady));
            client = bootstrap.connect(transport.getLocalAddress()).sync().channel();
            assertTrue(client.isActive(), "WebRTC data channel did not open");
            assertTrue(sessionReady.await(20, TimeUnit.SECONDS), "Bedrock client session was not created");
            BedrockClientSession session = clientSession.get();
            assertNotNull(session, "Bedrock client session was not created");
            RequestNetworkSettingsPacket request = new RequestNetworkSettingsPacket();
            request.setProtocolVersion(2259);
            session.sendPacketImmediately(request);

            assertTrue(resourcePackStack.await(30, TimeUnit.SECONDS), "Client did not receive ResourcePackStackPacket");
        } finally {
            if (client != null) {
                client.close().awaitUninterruptibly();
            }
            clientGroup.shutdownGracefully(0, 1, TimeUnit.SECONDS).awaitUninterruptibly();
            clientSessions.close();
        }
    }

    private static LoginPacket login(KeyPair keys, String xuid) throws Exception {
        String publicKey = Base64.getEncoder().encodeToString(keys.getPublic().getEncoded());
        JsonWebSignature clientData = new JsonWebSignature();
        clientData.setAlgorithmHeaderValue("ES384");
        clientData.setHeader("x5u", publicKey);
        clientData.setPayload(JsonUtil.toJson(Map.of("GameVersion", "1.26.70", "XUID", xuid)));
        clientData.setKey(keys.getPrivate());
        LoginPacket login = new LoginPacket();
        login.setProtocolVersion(2259);
        login.setAuthPayload(new TokenPayload("loopback-token", AuthType.SELF_SIGNED));
        login.setClientJwt(clientData.getCompactSerialization());
        return login;
    }

    private static final class ClientPipeline extends ChannelInitializer<Channel> {
        private final AtomicReference<BedrockClientSession> sessionReference;
        private final LoginPacket login;
        private final CountDownLatch resourcePackStack;
        private final CountDownLatch sessionReady;

        private ClientPipeline(AtomicReference<BedrockClientSession> sessionReference, LoginPacket login,
                               CountDownLatch resourcePackStack, CountDownLatch sessionReady) {
            this.sessionReference = sessionReference;
            this.login = login;
            this.resourcePackStack = resourcePackStack;
            this.sessionReady = sessionReady;
        }

        @Override
        protected void initChannel(Channel channel) {
            channel.attr(PacketDirection.ATTRIBUTE).set(PacketDirection.SERVER_BOUND);
            org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec codec = new BedrockPacketCodec_v3();
            codec.setCodec(Bedrock_v2259.CODEC);
            channel.pipeline()
                    .addLast("nether-net-unwrapper", new ChannelInboundHandlerAdapter() {
                        @Override
                        public void channelRead(ChannelHandlerContext context, Object message) {
                            if (message instanceof NetherNetPacket packet) {
                                context.fireChannelRead(packet.content().retainedSlice());
                                ReferenceCountUtil.release(message);
                            } else {
                                context.fireChannelRead(message);
                            }
                        }
                    })
                    .addLast(NetherNetFrameCodec.NAME, new NetherNetFrameCodec())
                    .addLast(CompressionCodec.NAME, new CompressionCodec(
                            new SimpleCompressionStrategy(new NoopCompression()), false))
                    .addLast(BedrockBatchDecoder.NAME, new BedrockBatchDecoder())
                    .addLast(BedrockBatchEncoder.NAME, new BedrockBatchEncoder())
                    .addLast(org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec.NAME, codec)
                    .addLast("client-errors", new ChannelInboundHandlerAdapter() {
                        @Override
                        public void exceptionCaught(ChannelHandlerContext context, Throwable cause) {
                            cause.printStackTrace();
                            context.close();
                        }
                    })
                    .addLast(BedrockPeer.NAME, new PowerTodiumBedrockPeer(channel, (peer, id) -> {
                        BedrockClientSession session = new BedrockClientSession(peer, id);
                        session.setPacketHandler(handler(session));
                        sessionReference.set(session);
                        sessionReady.countDown();
                        return session;
                    }));
        }

        private BedrockPacketHandler handler(BedrockClientSession session) {
            return new BedrockPacketHandler() {
                @Override
                public PacketSignal handlePacket(BedrockPacket packet) {
                    if (packet instanceof NetworkSettingsPacket settings) {
                        ((PowerTodiumBedrockPeer) session.getPeer()).setCompression(
                                settings.getCompressionAlgorithm(), settings.getCompressionThreshold());
                        session.sendPacketImmediately(login);
                    } else if (packet instanceof ResourcePacksInfoPacket) {
                        session.sendPacketImmediately(response(ResourcePackClientResponsePacket.Status.SEND_PACKS));
                    } else if (packet instanceof ResourcePackStackPacket) {
                        resourcePackStack.countDown();
                    }
                    return PacketSignal.HANDLED;
                }
            };
        }

        private static ResourcePackClientResponsePacket response(ResourcePackClientResponsePacket.Status status) {
            ResourcePackClientResponsePacket response = new ResourcePackClientResponsePacket();
            response.setStatus(status);
            return response;
        }
    }
}

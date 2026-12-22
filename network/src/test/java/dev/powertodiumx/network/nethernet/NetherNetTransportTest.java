package dev.powertodiumx.network.nethernet;

import dev.powertodiumx.bedrockcodec.BedrockPacketCodec;
import dev.powertodiumx.bedrockcodec.BedrockPacketFrame;
import dev.powertodiumx.network.ConnectionState;
import dev.powertodiumx.network.Session;
import dev.powertodiumx.network.SessionManager;
import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.util.ReferenceCountUtil;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannelFactory;
import org.cloudburstmc.netty.channel.nethernet.NetherNetConstants;
import org.cloudburstmc.netty.channel.nethernet.NetherNetPacket;
import org.cloudburstmc.netty.channel.nethernet.config.NetherChannelOption;
import org.cloudburstmc.netty.channel.nethernet.signaling.HttpSignalingSettings;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetHTTPClientSignaling;
import org.cloudburstmc.netty.util.nethernet.OperatorIdentity;
import org.cloudburstmc.netty.util.nethernet.TokenTrust;
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.cloudburstmc.protocol.bedrock.packet.PlayStatusPacket;
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetherNetTransportTest {
    @Test
    void servesNetherNetStatusOnLoopback() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        NetherNetSettings settings = new NetherNetSettings(
                new InetSocketAddress("127.0.0.1", port),
                OperatorIdentity.generate("loopback.test"),
                TokenTrust.ANY,
                new org.cloudburstmc.netty.channel.nethernet.signaling.PongData.Builder()
                        .setServerName("PowerTodiumX")
                        .setProtocol(2259)
                        .setVersion("1.26.70")
                        .setTransportLayer(2)
                        .build(),
                true,
                false);
        try (NetherNetTransport transport = new NetherNetTransport(
                settings, new SessionManager(), new BedrockPacketCodec(Bedrock_v2259.CODEC),
                (session, packet, reliable) -> { })) {
            transport.start();

            HttpResponse<String> response = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v1/join")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());

            assertEquals(200, response.statusCode());
            assertTrue(response.body().contains("\"protocol\":2259"));
            assertTrue(transport.isActive());
            assertEquals(port, transport.getLocalAddress().getPort());
            assertEquals(7551, NetherNetConstants.DISCOVERY_PORT);
        }
    }

    @Test
    void opensDataChannelAndRoutesBedrockPacketOnLoopback() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        OperatorIdentity serverIdentity = OperatorIdentity.generate("loopback.test");
        OperatorIdentity clientIdentity = OperatorIdentity.generate("client.test")
                .forPlayer("2535000000000001", "LoopbackPlayer");
        NetherNetSettings settings = new NetherNetSettings(
                new InetSocketAddress("127.0.0.1", port),
                serverIdentity,
                TokenTrust.pinnedTo(clientIdentity.publicKey()),
                new org.cloudburstmc.netty.channel.nethernet.signaling.PongData.Builder()
                        .setServerName("PowerTodiumX")
                        .setProtocol(2259)
                        .setVersion("1.26.70")
                        .setTransportLayer(2)
                        .build(),
                true,
                false);
        BedrockPacketCodec codec = new BedrockPacketCodec(Bedrock_v2259.CODEC);
        CountDownLatch received = new CountDownLatch(1);
        CountDownLatch clientReceived = new CountDownLatch(1);
        SessionManager sessions = new SessionManager();
        EventLoopGroup clientGroup = new NioEventLoopGroup(1);
        Channel client = null;
        try (NetherNetTransport transport = new NetherNetTransport(settings, sessions, codec,
                (session, packet, reliable) -> {
                    if (packet instanceof RequestNetworkSettingsPacket && reliable) {
                        received.countDown();
                    }
                })) {
            transport.start();
            Bootstrap bootstrap = new Bootstrap()
                    .group(clientGroup)
                    .channelFactory(NetherNetChannelFactory.client(
                            new NetherNetHTTPClientSignaling(HttpSignalingSettings.DEFAULT)))
                    .option(NetherChannelOption.NETHER_CLIENT_HANDSHAKE_TIMEOUT_MS, 20_000)
                    .option(NetherChannelOption.NETHER_CLIENT_MAX_HANDSHAKE_ATTEMPTS, 1)
                    .option(NetherChannelOption.NETHER_CLIENT_IDENTITY, clientIdentity)
                    .option(NetherChannelOption.NETHER_CLIENT_SERVER_TRUST, TokenTrust.pinnedTo(serverIdentity.publicKey()))
                    .handler(new ChannelInboundHandlerAdapter() {
                        @Override
                        public void channelRead(ChannelHandlerContext ctx, Object message) {
                            if (!(message instanceof NetherNetPacket) && !(message instanceof ByteBuf)) {
                                ctx.fireChannelRead(message);
                                return;
                            }
                            try {
                                ByteBuf content = message instanceof NetherNetPacket netherNetPacket
                                        ? netherNetPacket.content() : (ByteBuf) message;
                                byte[] data = new byte[content.readableBytes()];
                                content.getBytes(content.readerIndex(), data);
                                try (BedrockPacketFrame frame = codec.decode(data)) {
                                    if (frame.packet() instanceof PlayStatusPacket) {
                                        clientReceived.countDown();
                                    }
                                }
                            } finally {
                                ReferenceCountUtil.release(message);
                            }
                        }
                    });
            client = bootstrap.connect(transport.getLocalAddress()).sync().channel();
            assertTrue(client.isActive(), "WebRTC data channel did not open");

            RequestNetworkSettingsPacket packet = new RequestNetworkSettingsPacket();
            packet.setProtocolVersion(2259);
            client.writeAndFlush(new NetherNetPacket(Unpooled.wrappedBuffer(codec.encode(packet)), true)).sync();
            assertTrue(received.await(20, TimeUnit.SECONDS), "Bedrock packet was not routed");
            assertEquals(1, sessions.size());
            Session serverSession = sessions.findByState(ConnectionState.CONNECTED).get(0);
            PlayStatusPacket status = new PlayStatusPacket();
            status.setStatus(PlayStatusPacket.Status.PLAYER_SPAWN);
            transport.send(serverSession, status);
            assertTrue(clientReceived.await(20, TimeUnit.SECONDS), "Server packet was not delivered");
        } finally {
            if (client != null) {
                client.close().awaitUninterruptibly();
            }
            clientGroup.shutdownGracefully(0, 1, TimeUnit.SECONDS).awaitUninterruptibly();
        }
    }
}

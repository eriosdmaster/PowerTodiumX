package dev.powertodiumx.network.nethernet;

import dev.powertodiumx.bedrockcodec.BedrockPacketCodec;
import dev.powertodiumx.bedrockcodec.BedrockPacketFrame;
import dev.powertodiumx.network.ConnectionId;
import dev.powertodiumx.network.ConnectionState;
import dev.powertodiumx.network.Session;
import dev.powertodiumx.network.SessionManager;
import dev.powertodiumx.utilities.Preconditions;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.util.ReferenceCountUtil;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannelFactory;
import org.cloudburstmc.netty.channel.nethernet.NetherNetPacket;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetHTTPServerSignaling;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class NetherNetTransport implements AutoCloseable {
    private final NetherNetSettings settings;
    private final SessionManager sessionManager;
    private final BedrockPacketCodec packetCodec;
    private final BedrockPacketHandler packetHandler;
    private final Map<Channel, ConnectionId> connections = new ConcurrentHashMap<>();
    private EventLoopGroup eventLoopGroup;
    private NetherNetHTTPServerSignaling signaling;
    private Channel serverChannel;

    public NetherNetTransport(NetherNetSettings settings, SessionManager sessionManager,
                              BedrockPacketCodec packetCodec, BedrockPacketHandler packetHandler) {
        this.settings = Preconditions.requireNonNull(settings, "settings");
        this.sessionManager = Preconditions.requireNonNull(sessionManager, "sessionManager");
        this.packetCodec = Preconditions.requireNonNull(packetCodec, "packetCodec");
        this.packetHandler = Preconditions.requireNonNull(packetHandler, "packetHandler");
    }

    public synchronized void start() throws InterruptedException {
        if (serverChannel != null) {
            throw new IllegalStateException("NetherNet transport is already started");
        }
        settings.validate();
        NetherNetHTTPServerSignaling.Builder signalingBuilder = new NetherNetHTTPServerSignaling.Builder()
                .setIdentity(settings.identity())
                .setTokenTrust(settings.tokenTrust())
                .setMotd(settings.motd())
                .setServeHttp(settings.serveHttp())
                .setRequiresTls(settings.requiresTls());
        if (settings.sslContext() != null) {
            signalingBuilder.setSslContext(settings.sslContext());
        }
        signaling = signalingBuilder.build();
        eventLoopGroup = new NioEventLoopGroup(1);
        try {
            serverChannel = new ServerBootstrap()
                    .group(eventLoopGroup)
                    .channelFactory(NetherNetChannelFactory.server(signaling))
                    .childHandler(new ChannelInitializer<Channel>() {
                        @Override
                        protected void initChannel(Channel channel) {
                            channel.pipeline().addLast(new ConnectionHandler());
                        }
                    })
                    .bind(settings.bindAddress())
                    .sync()
                    .channel();
        } catch (InterruptedException | RuntimeException exception) {
            closeResources();
            throw exception;
        }
    }

    public synchronized boolean isActive() {
        return serverChannel != null && serverChannel.isActive();
    }

    public synchronized InetSocketAddress getLocalAddress() {
        if (serverChannel == null) {
            throw new IllegalStateException("NetherNet transport is not started");
        }
        return (InetSocketAddress) serverChannel.localAddress();
    }

    public NetherNetHTTPServerSignaling getSignaling() {
        return signaling;
    }

    public void send(Session session, BedrockPacket packet) {
        Preconditions.requireNonNull(session, "session");
        Preconditions.requireNonNull(packet, "packet");
        Channel channel = connections.entrySet().stream()
                .filter(entry -> entry.getValue().equals(session.getId()))
                .map(Map.Entry::getKey)
                .filter(Channel::isActive)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No active NetherNet channel for session " + session.getId()));
        channel.writeAndFlush(new NetherNetPacket(Unpooled.wrappedBuffer(packetCodec.encode(packet)), true));
    }

    @Override
    public synchronized void close() {
        closeResources();
    }

    private void closeResources() {
        if (serverChannel != null) {
            serverChannel.close().awaitUninterruptibly();
            serverChannel = null;
        }
        if (signaling != null) {
            signaling.close();
            signaling = null;
        }
        for (ConnectionId id : connections.values()) {
            sessionManager.remove(id);
        }
        connections.clear();
        if (eventLoopGroup != null) {
            eventLoopGroup.shutdownGracefully(0, 1, java.util.concurrent.TimeUnit.SECONDS).awaitUninterruptibly();
            eventLoopGroup = null;
        }
    }

    private final class ConnectionHandler extends ChannelInboundHandlerAdapter {
        private ConnectionId connectionId;
        private boolean reliable = true;

        @Override
        public void channelActive(ChannelHandlerContext ctx) {
            SocketAddress remoteAddress = ctx.channel().remoteAddress();
            if (remoteAddress != null) {
                Session session = sessionManager.open(remoteAddress);
                connectionId = session.getId();
                connections.put(ctx.channel(), connectionId);
                session.transitionTo(ConnectionState.CONNECTED);
            }
            ctx.fireChannelActive();
        }

        @Override
        public void userEventTriggered(ChannelHandlerContext ctx, Object event) {
            if (event instanceof NetherNetPacket.Delivery delivery) {
                reliable = delivery.reliable();
            }
            ctx.fireUserEventTriggered(event);
        }

        @Override
        public void channelRead(ChannelHandlerContext ctx, Object message) {
            if (!(message instanceof ByteBuf buffer) && !(message instanceof NetherNetPacket packet)) {
                ctx.fireChannelRead(message);
                return;
            }
            ByteBuf content = message instanceof NetherNetPacket netherNetPacket
                    ? netherNetPacket.content() : (ByteBuf) message;
            byte[] data = new byte[content.readableBytes()];
            content.getBytes(content.readerIndex(), data);
            try (BedrockPacketFrame frame = packetCodec.decode(data)) {
                Session session = connectionId == null ? null : sessionManager.find(connectionId).orElse(null);
                if (session != null) {
                    packetHandler.handle(session, frame.packet(), reliable);
                }
            } finally {
                ReferenceCountUtil.release(message);
            }
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            ConnectionId id = connections.remove(ctx.channel());
            if (id != null) {
                sessionManager.remove(id);
            }
            ctx.fireChannelInactive();
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            ctx.close();
        }
    }
}

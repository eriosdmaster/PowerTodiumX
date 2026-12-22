package dev.powertodiumx.network.nethernet;

import dev.powertodiumx.network.Session;
import dev.powertodiumx.network.session.ClientSessionManager;
import dev.powertodiumx.network.session.SessionPacketSender;
import io.netty.channel.Channel;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChildChannel;
import org.cloudburstmc.netty.util.nethernet.PlayerInfo;
import org.cloudburstmc.netty.util.nethernet.TransportIdentityBinding;
import org.cloudburstmc.protocol.bedrock.BedrockPeer;
import org.cloudburstmc.protocol.bedrock.BedrockServerSession;
import org.cloudburstmc.protocol.bedrock.PacketDirection;
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.cloudburstmc.protocol.bedrock.data.PacketCompressionAlgorithm;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.CompressionCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.NoopCompression;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.SimpleCompressionStrategy;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec_v3;
import org.cloudburstmc.protocol.bedrock.netty.initializer.BedrockServerInitializer;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

import java.security.PublicKey;
import java.util.function.Function;

public final class PowerTodiumBedrockInitializer extends BedrockServerInitializer {
    private static final NetherNetFrameCodec FRAME_CODEC = new NetherNetFrameCodec();

    private final ClientSessionManager clientSessions;
    private final Function<Channel, Session> sessionResolver;

    public PowerTodiumBedrockInitializer(ClientSessionManager clientSessions,
                                         Function<Channel, Session> sessionResolver) {
        this.clientSessions = java.util.Objects.requireNonNull(clientSessions, "clientSessions");
        this.sessionResolver = java.util.Objects.requireNonNull(sessionResolver, "sessionResolver");
    }

    @Override
    protected void preInitChannel(Channel channel) {
        channel.attr(PacketDirection.ATTRIBUTE).set(PacketDirection.CLIENT_BOUND);
        channel.pipeline()
                .addLast(NetherNetFrameCodec.NAME, FRAME_CODEC)
                .addLast(CompressionCodec.NAME, new CompressionCodec(
                        new SimpleCompressionStrategy(new NoopCompression()), false));
    }

    @Override
    protected void initPacketCodec(Channel channel) {
        BedrockPacketCodec codec = new BedrockPacketCodec_v3();
        codec.setCodec(Bedrock_v2259.CODEC);
        channel.pipeline().addLast(BedrockPacketCodec.NAME, codec);
    }

    @Override
    protected BedrockPeer createPeer(Channel channel) {
        return new PowerTodiumBedrockPeer(channel, this::createSession);
    }

    @Override
    protected void initSession(BedrockServerSession session) {
        if (session.isSubClient()) {
            return;
        }
        Session owner = sessionResolver.apply(session.getPeer().getChannel());
        if (owner == null) {
            session.close("Unknown PowerTodiumX session");
            return;
        }
        clientSessions.register(owner, new CloudburstSessionPacketSender(session));
        session.setPacketHandler(clientSessions.handler(owner));
    }

    private static final class CloudburstSessionPacketSender implements SessionPacketSender {
        private final BedrockServerSession session;

        private CloudburstSessionPacketSender(BedrockServerSession session) {
            this.session = session;
        }

        @Override
        public void send(BedrockPacket packet) {
            session.sendPacketImmediately(packet);
        }

        @Override
        public void compression(PacketCompressionAlgorithm algorithm, int threshold) {
            ((PowerTodiumBedrockPeer) session.getPeer()).setCompression(algorithm, threshold);
        }

        @Override
        public void validateIdentity(PublicKey publicKey, String xuid) {
            String mismatch = TransportIdentityBinding.mismatch(session.getPeer().getChannel(), publicKey);
            if (mismatch != null) {
                throw new SecurityException(mismatch);
            }
            if (xuid != null && !xuid.isBlank()) {
                PlayerInfo player = session.getPeer().getChannel().attr(NetherNetChildChannel.PLAYER_INFO).get();
                if (player == null || !xuid.equals(player.xuid())) {
                    throw new SecurityException("The transport and login XUIDs do not match");
                }
            }
        }

        @Override
        public void close() {
            if (session.isConnected()) {
                session.getPeer().close("Disconnected");
            }
        }
    }
}

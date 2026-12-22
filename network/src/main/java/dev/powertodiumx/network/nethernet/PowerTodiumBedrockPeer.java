package dev.powertodiumx.network.nethernet;

import org.cloudburstmc.protocol.bedrock.BedrockPeer;
import org.cloudburstmc.protocol.bedrock.BedrockSessionFactory;
import org.cloudburstmc.protocol.bedrock.data.PacketCompressionAlgorithm;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.CompressionStrategy;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.NoopCompression;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.SimpleCompressionStrategy;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.SnappyCompression;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.ZlibCompression;
import org.cloudburstmc.protocol.common.util.Zlib;

import javax.crypto.SecretKey;

final class PowerTodiumBedrockPeer extends BedrockPeer {
    PowerTodiumBedrockPeer(io.netty.channel.Channel channel, BedrockSessionFactory sessionFactory) {
        super(channel, sessionFactory);
    }

    void setCompression(PacketCompressionAlgorithm algorithm, int threshold) {
        CompressionStrategy strategy = switch (algorithm) {
            case ZLIB -> new SimpleCompressionStrategy(new ZlibCompression(Zlib.RAW));
            case SNAPPY -> new SimpleCompressionStrategy(new SnappyCompression());
            case NONE -> new SimpleCompressionStrategy(new NoopCompression());
        };
        super.setCompression(new ThresholdCompressionStrategy(strategy, threshold));
    }

    @Override
    public void enableEncryption(SecretKey key) {
        throw new UnsupportedOperationException("NetherNet sessions are encrypted by DTLS");
    }
}

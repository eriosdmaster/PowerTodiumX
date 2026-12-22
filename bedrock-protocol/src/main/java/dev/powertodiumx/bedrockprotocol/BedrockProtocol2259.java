package dev.powertodiumx.bedrockprotocol;

import dev.powertodiumx.bedrockcodec.BedrockPacketCodec;
import dev.powertodiumx.bedrockcodec.BedrockPacketFrame;
import dev.powertodiumx.bedrockdata.ProtocolVersions;
import dev.powertodiumx.utilities.Preconditions;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodecHelper;
import org.cloudburstmc.protocol.bedrock.codec.BedrockPacketDefinition;
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

import java.util.Set;

public final class BedrockProtocol2259 {
    public static final int PROTOCOL_VERSION = ProtocolVersions.BEDROCK_2259;
    public static final String MINECRAFT_VERSION = ProtocolVersions.MINECRAFT_1_26_70;
    public static final String MINECRAFT_VERSION_1_26_71 = ProtocolVersions.MINECRAFT_1_26_71;

    private final BedrockCodec codec;
    private final BedrockPacketCodec packetCodec;

    public BedrockProtocol2259() {
        this(Bedrock_v2259.CODEC);
    }

    public BedrockProtocol2259(BedrockCodec codec) {
        this.codec = Preconditions.requireNonNull(codec, "codec");
        if (codec.getProtocolVersion() != PROTOCOL_VERSION) {
            throw new IllegalArgumentException("Codec is not protocol 2259: " + codec.getProtocolVersion());
        }
        this.packetCodec = new BedrockPacketCodec(codec);
    }

    public int getProtocolVersion() {
        return PROTOCOL_VERSION;
    }

    public String getMinecraftVersion() {
        return codec.getMinecraftVersion();
    }

    public boolean supportsMinecraftVersion(String version) {
        return ProtocolVersions.isSupportedMinecraftVersion(version);
    }

    public BedrockCodec getCodec() {
        return codec;
    }

    public BedrockPacketCodec getPacketCodec() {
        return packetCodec;
    }

    public BedrockCodecHelper createHelper() {
        return codec.createHelper();
    }

    public BedrockPacketDefinition<?> getPacketDefinition(int packetId) {
        return codec.getPacketDefinition(packetId);
    }

    public Set<Integer> getPacketIds() {
        return packetCodec.packetIds();
    }

    public boolean supportsPacket(int packetId) {
        return packetCodec.supports(packetId);
    }

    public byte[] encode(BedrockPacket packet) {
        return packetCodec.encode(packet);
    }

    public byte[] encode(BedrockPacketFrame frame) {
        return packetCodec.encode(frame);
    }

    public BedrockPacketFrame decode(byte[] data) {
        return packetCodec.decode(data);
    }
}

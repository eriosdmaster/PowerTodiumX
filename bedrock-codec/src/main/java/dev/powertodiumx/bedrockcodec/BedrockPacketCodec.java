package dev.powertodiumx.bedrockcodec;

import dev.powertodiumx.utilities.Preconditions;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodecHelper;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.UnknownPacket;
import org.cloudburstmc.protocol.common.util.VarInts;

import io.netty.util.ReferenceCounted;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public final class BedrockPacketCodec {
    private final BedrockCodec codec;

    public BedrockPacketCodec(BedrockCodec codec) {
        this.codec = Preconditions.requireNonNull(codec, "codec");
    }

    public byte[] encode(BedrockPacketFrame frame) {
        Preconditions.requireNonNull(frame, "frame");
        int actualPacketId = packetId(frame.packet());
        if (actualPacketId != frame.packetId()) {
            throw new IllegalArgumentException("Frame packet ID does not match packet: "
                    + frame.packetId() + " != " + actualPacketId);
        }
        ByteBuf buffer = Unpooled.buffer();
        try {
            int header = frame.packetId()
                    | (frame.senderSubClientId() << 10)
                    | (frame.targetSubClientId() << 12);
            VarInts.writeUnsignedInt(buffer, header);
            codec.tryEncode(codec.createHelper(), buffer, frame.packet());
            return ByteBufUtil.bytes(buffer);
        } finally {
            buffer.release();
        }
    }

    public byte[] encode(BedrockPacket packet) {
        Preconditions.requireNonNull(packet, "packet");
        return encode(new BedrockPacketFrame(packetId(packet), 0, 0, packet));
    }

    public BedrockPacketFrame decode(byte[] data) {
        Preconditions.requireNonNull(data, "data");
        ByteBuf buffer = Unpooled.wrappedBuffer(data);
        try {
            int header = VarInts.readUnsignedInt(buffer);
            int packetId = header & 0x3ff;
            int sender = (header >>> 10) & 3;
            int target = (header >>> 12) & 3;
            BedrockPacket packet = codec.tryDecode(codec.createHelper(), buffer, packetId);
            try {
                if (buffer.isReadable()) {
                    throw new IllegalArgumentException("Packet has " + buffer.readableBytes() + " trailing bytes");
                }
                return new BedrockPacketFrame(packetId, sender, target, packet);
            } catch (RuntimeException | Error exception) {
                if (packet instanceof ReferenceCounted referenceCounted && referenceCounted.refCnt() > 0) {
                    referenceCounted.release();
                }
                throw exception;
            }
        } finally {
            buffer.release();
        }
    }

    public int packetId(BedrockPacket packet) {
        Preconditions.requireNonNull(packet, "packet");
        if (packet instanceof UnknownPacket unknown) {
            return unknown.getPacketId();
        }
        var definition = codec.getPacketDefinition(packet.getClass());
        if (definition == null) {
            throw new IllegalArgumentException("Unregistered packet: " + packet.getClass().getName());
        }
        return definition.getId();
    }

    public boolean supports(int packetId) {
        return codec.getPacketDefinition(packetId) != null;
    }

    public Set<Integer> packetIds() {
        return IntStream.range(0, 1024)
                .filter(this::supports)
                .boxed()
                .collect(Collectors.toUnmodifiableSet());
    }

    public BedrockCodec getCodec() {
        return codec;
    }

    public BedrockCodecHelper createHelper() {
        return codec.createHelper();
    }
}
